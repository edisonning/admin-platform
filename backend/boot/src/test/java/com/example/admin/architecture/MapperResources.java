package com.example.admin.architecture;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.admin.modules.system.mapper.UserMapper;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.lang.reflect.Modifier;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

final class MapperResources {
    private static final String MODULES = "com.example.admin.modules";
    private static final Path RESOURCES = Path.of("modules/src/main/resources");
    private static final Path MIGRATIONS = RESOURCES.resolve("db/migration");
    private static final Pattern VERSIONED_SQL = Pattern.compile("V([0-9]+)__([^\\s].*)\\.sql");
    private record Published(String name, String sha256) {}
    private static final List<Published> PUBLISHED = List.of(
            new Published("V1__init_system.sql", "99fe7c3887fbe37793015bb4b0d1147a4d8de9c11433c09b3007d99ae025f9bf"),
            new Published("V2__user_lifecycle.sql", "d5e1238be23c13c82e6b5ec9afa232f228429bfc969900dc9c76df9bed1f0238"),
            new Published("V3__operation_log.sql", "7de6b5f5a02a2d3e22ff7dea74b8cb76803cce1bf26ad34e398d192308a4a965"));
    private static final Set<String> STATEMENTS = Set.of("select", "update", "insert", "delete");

    static void verify(Path backend) throws Exception {
        var classes = new ClassFileImporter().importUrl(UserMapper.class.getProtectionDomain().getCodeSource().getLocation());
        verify(backend, classes);
    }

    static void verify(Path backend, JavaClasses classes) throws Exception {
        Map<Path, Class<?>> expected = new HashMap<>();
        for (var type : classes) {
            String pkg = type.getPackageName();
            boolean mapperPackage = pkg.matches("com\\.example\\.admin\\.modules\\.[^.]+\\.mapper");
            if (!mapperPackage && !type.isAnnotatedWith(Mapper.class) && !type.isAssignableTo(BaseMapper.class)
                    && !type.getSimpleName().endsWith("Mapper")) continue;
            assertThat(mapperPackage).as("mapper package: %s", type.getName()).isTrue();
            assertThat(type.isAnnotatedWith(Mapper.class)).as("missing @Mapper: %s", type.getName()).isTrue();
            assertThat(type.isInterface()).as(type.getName()).isTrue();
            assertThat(type.getSimpleName()).endsWith("Mapper");
            String module = pkg.substring(MODULES.length() + 1, pkg.lastIndexOf('.'));
            Path path = backend.resolve(RESOURCES).resolve("mapper").resolve(module).resolve(type.getSimpleName() + ".xml");
            assertThat(expected.put(path, type.reflect())).as("duplicate %s", path).isNull();
        }
        assertThat(expected).as("production mappers").isNotEmpty();
        verify(backend, expected);
    }

    static void verify(Path backend, Map<Path, Class<?>> expected) throws Exception {
        Set<Path> actual = new HashSet<>();
        Set<String> migrations = new HashSet<>();
        try (var projects = Files.list(backend)) {
            for (Path root : projects.map(p -> p.resolve("src/main/resources")).filter(Files::isDirectory).toList()) {
                scanResources(root, backend.resolve(MIGRATIONS), actual, migrations);
            }
        }
        assertThat(actual).containsExactlyInAnyOrderElementsOf(expected.keySet());
        var configuration = new Configuration();
        for (Path path : actual) {
            parse(configuration, expected.get(path), Files.readString(path));
        }
        // Resolve pending includes and result maps only after all XML files load.
        var registered = configuration.getMappedStatementNames();
        for (Class<?> mapper : expected.values()) {
            for (String method : methods(mapper)) {
                assertThat(registered).contains(mapper.getName() + "." + method);
            }
        }
        verifyMigrations(backend.resolve(MIGRATIONS), migrations);
    }

    private static void verifyMigrations(Path directory, Set<String> migrations) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        BigInteger latest = BigInteger.ZERO;
        for (Published migration : PUBLISHED) {
            assertThat(migrations).as("published %s", migration.name()).contains(migration.name());
            Path file = directory.resolve(migration.name());
            byte[] hash = digest.digest(Files.readAllBytes(file));
            assertThat(HexFormat.of().formatHex(hash)).as("published %s", migration.name()).isEqualTo(migration.sha256());
            BigInteger version = versionOf(migration.name());
            assertThat(version).as("published migration order: %s", migration.name()).isGreaterThan(latest);
            latest = version;
        }
        Map<BigInteger, String> versions = new HashMap<>();
        for (String name : migrations) {
            BigInteger version = versionOf(name);
            String previous = versions.putIfAbsent(version, name);
            assertThat(previous).as("duplicate migration version: %s and %s", previous, name).isNull();
            if (PUBLISHED.stream().noneMatch(item -> item.name().equals(name))) {
                assertThat(version).as("non-append migration: %s", name).isGreaterThan(latest);
            }
        }
    }

    private static BigInteger versionOf(String name) {
        var match = VERSIONED_SQL.matcher(name);
        assertThat(match.matches()).as("invalid migration filename: %s", name).isTrue();
        return new BigInteger(match.group(1));
    }

    private static void scanResources(Path root, Path directory, Set<Path> actual, Set<String> migrations)
            throws java.io.IOException {
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String name = file.getFileName().toString();
                if (name.endsWith("Mapper.xml") || (file.startsWith(root.resolve("mapper")) && name.endsWith(".xml"))) {
                    actual.add(file);
                }
                if (name.matches("(?i).*\\.sql")) {
                    assertThat(file.getParent()).as("SQL outside %s: %s", MIGRATIONS, file).isEqualTo(directory);
                    migrations.add(name);
                }
            }
        }
    }

    static Set<String> methods(Class<?> mapper) {
        Set<String> names = new HashSet<>();
        Set<String> inherited = new HashSet<>();
        for (var method : mapper.getMethods()) {
            if (method.isSynthetic() || Modifier.isStatic(method.getModifiers())) continue;
            if (method.getDeclaringClass().isAssignableFrom(BaseMapper.class)) {
                inherited.add(method.getName());
            } else if (Modifier.isAbstract(method.getModifiers())) {
                assertThat(names.add(method.getName())).as("overload: %s", method).isTrue();
            }
        }
        inherited.retainAll(names);
        assertThat(inherited).as("MP overload: %s", mapper).isEmpty();
        return names;
    }

    static void parse(Configuration configuration, Class<?> mapper, String xml) throws Exception {
        // MyBatis reparses this input: allow only its bundled mapper DTD and no entity declarations.
        var factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        var document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        var dtd = document.getDoctype();
        assertThat(dtd).as("DOCTYPE").isNotNull();
        assertThat(dtd.getInternalSubset()).as("DOCTYPE internal subset").isNull();
        assertThat(dtd.getSystemId()).as("DOCTYPE").matches("https?://mybatis\\.org/dtd/mybatis-3-mapper\\.dtd");
        Element root = document.getDocumentElement();
        assertThat(root.getAttribute("namespace")).as("namespace").isEqualTo(mapper.getName());
        assertThat(root.getTextContent()).as(mapper.getName()).doesNotContain("${");
        Set<String> ids = new HashSet<>();
        var elements = root.getElementsByTagName("*");
        for (int i = 0; i < elements.getLength(); i++) {
            Element element = (Element) elements.item(i);
            var attributes = element.getAttributes();
            for (int j = 0; j < attributes.getLength(); j++) {
                assertThat(attributes.item(j).getNodeValue()).as(mapper.getName()).doesNotContain("${");
            }
            if (STATEMENTS.contains(element.getTagName())) {
                String id = element.getAttribute("id");
                assertThat(ids.add(id)).as("duplicate: %s.%s", mapper.getName(), id).isTrue();
            }
        }
        assertThat(ids).as(mapper.getName()).containsExactlyInAnyOrderElementsOf(methods(mapper));
        new XMLMapperBuilder(new StringReader(xml), configuration, mapper.getName(), configuration.getSqlFragments()).parse();
    }
}

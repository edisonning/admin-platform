package com.example.admin.architecture;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.apache.ibatis.builder.BuilderException;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MapperXmlTest {
    private static final String QUERY = "<select id=\"lookup\" resultType=\"int\">SELECT 1</select>";

    interface SampleMapper extends BaseMapper<Object> {
        int lookup();
    }

    interface OverloadedMapper {
        int lookup();
        int lookup(long id);
    }

    interface ShadowMapper extends BaseMapper<Object> {
        int selectList(String filter);
    }

    @Test
    void productionResourcesMatchMappersAndMigrationPolicy() throws Exception {
        MapperResources.verify(Path.of("..").toRealPath());
    }

    @Test
    void mappersCannotAvoidPairingByMovingOutOfTheMapperPackage(@TempDir Path root) {
        var misplaced = new ClassFileImporter().importClasses(SampleMapper.class);
        assertThatThrownBy(() -> MapperResources.verify(root, misplaced))
                .hasMessageContaining("mapper package").hasMessageContaining("SampleMapper");
    }

    @Test
    void onlyCustomMethodsRequireStatements() throws Exception {
        check(QUERY);
        assertThatThrownBy(() -> check("")).hasMessageContaining("lookup");
        assertThatThrownBy(() -> check(QUERY + QUERY.replace("lookup", "unused"))).hasMessageContaining("unused");
        assertThatThrownBy(() -> check(QUERY + QUERY)).hasMessageContaining("duplicate").hasMessageContaining("lookup");
        assertThatThrownBy(() -> MapperResources.methods(OverloadedMapper.class))
                .hasMessageContaining("overload").hasMessageContaining("lookup");
        assertThatThrownBy(() -> MapperResources.methods(ShadowMapper.class))
                .hasMessageContaining("overload").hasMessageContaining("selectList");
    }

    @Test
    void rejectsWrongNamespaceAndInvalidMyBatisMapping() {
        assertThatThrownBy(() -> parse(xml(QUERY).replace("SampleMapper", "WrongMapper")))
                .hasMessageContaining("namespace");
        assertThatThrownBy(() -> check(QUERY.replace("int", "no.such.Type")))
                .isInstanceOf(BuilderException.class).hasMessageContaining("no.such.Type");
    }

    @Test
    void rejectsTextSubstitutionAndExternalEntities() {
        for (String value : Set.of("${column}", "&#36;{column}", "<![CDATA[${column}]]>")) {
            assertThatThrownBy(() -> check(QUERY.replace("SELECT 1", "SELECT " + value))).hasMessageContaining("${");
        }
        assertThatThrownBy(() -> parse(xml(QUERY).replace(".dtd\">", ".dtd\" [<!ENTITY x SYSTEM 'file:///missing'>]>")
                .replace("SELECT 1", "SELECT &x;"))).hasMessageContaining("DOCTYPE");
    }

    @Test
    void rejectsMissingAndOrphanXmlAndMisplacedSql(@TempDir Path root) throws Exception {
        Path resources = Files.createDirectories(root.resolve("modules/src/main/resources"));
        Map<Path, Class<?>> expected = Map.of(resources.resolve("mapper/sample/SampleMapper.xml"), SampleMapper.class);
        assertThatThrownBy(() -> MapperResources.verify(root, expected)).hasMessageContaining("SampleMapper.xml");
        Path orphan = Files.createFile(resources.resolve("OrphanMapper.xml"));
        assertThatThrownBy(() -> MapperResources.verify(root, expected)).hasMessageContaining("OrphanMapper.xml");
        Files.delete(orphan);
        Files.createFile(resources.resolve("stray.sql"));
        assertThatThrownBy(() -> MapperResources.verify(root, expected)).hasMessageContaining("stray.sql");
    }

    @Test
    void rejectsModifiedPublishedMigration(@TempDir Path root) throws Exception {
        Path migration = Files.createDirectories(root.resolve("modules/src/main/resources/db/migration"));
        Files.writeString(migration.resolve("V1__init_system.sql"), "SELECT 1;");
        assertThatThrownBy(() -> MapperResources.verify(root, Map.of())).hasMessageContaining("published V1");
    }

    private static Path copyMigrations(Path root) throws Exception {
        Path directory = Path.of("modules/src/main/resources/db/migration");
        Path copy = Files.createDirectories(root.resolve(directory));
        try (var files = Files.list(Path.of("..").resolve(directory))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Files.copy(file, copy.resolve(file.getFileName()));
            }
        }
        MapperResources.verify(root, Map.of());
        return copy;
    }

    @ParameterizedTest
    @ValueSource(strings = {"V2__user_lifecycle.sql", "V3__operation_log.sql"})
    void rejectsEditsToLaterPublishedMigrations(String name, @TempDir Path root) throws Exception {
        Path file = copyMigrations(root).resolve(name);
        Files.writeString(file, "-- changed history\n", java.nio.file.StandardOpenOption.APPEND);
        assertThatThrownBy(() -> MapperResources.verify(root, Map.of()))
                .isInstanceOf(AssertionError.class).hasMessageContaining("published " + name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"delete", "rename"})
    void requiresOriginalPublishedPath(String change, @TempDir Path root) throws Exception {
        Path file = copyMigrations(root).resolve("V2__user_lifecycle.sql");
        if (change.equals("delete")) Files.delete(file);
        else Files.move(file, file.resolveSibling("V2__other.sql"));
        assertThatThrownBy(() -> MapperResources.verify(root, Map.of()))
                .isInstanceOf(AssertionError.class).hasMessageContaining("published V2__user_lifecycle.sql");
    }

    @ParameterizedTest
    @ValueSource(strings = {"framework/src/main/resources/db/migration", "boot/src/main/resources/db/migration",
            "modules/src/main/resources/db/migration/nested"})
    void migrationsBelongOnlyInTheModulesMigrationDirectory(String directory, @TempDir Path root) throws Exception {
        copyMigrations(root);
        Files.writeString(Files.createDirectories(root.resolve(directory)).resolve("V4__misplaced.sql"), "SELECT 1;");
        assertThatThrownBy(() -> MapperResources.verify(root, Map.of()))
                .isInstanceOf(AssertionError.class).hasMessageContaining("SQL outside").hasMessageContaining("V4__misplaced.sql");
    }

    @ParameterizedTest
    @ValueSource(strings = {"patch.sql", "V4_bad.sql", "V4__.sql", "V4.1__part.sql", "V4__case.SQL",
            "V0__earlier.sql", "V2__another.sql", "V9999__collision.sql", "V09999__alias.sql"})
    void acceptsNewVersionsButRejectsInvalidOrRepeatedOnes(String invalid, @TempDir Path root) throws Exception {
        Path directory = copyMigrations(root);
        Files.writeString(directory.resolve("V9999__valid_append.sql"), "SELECT 1;");
        MapperResources.verify(root, Map.of());
        Files.writeString(directory.resolve(invalid), "SELECT 2;");
        assertThatThrownBy(() -> MapperResources.verify(root, Map.of()))
                .isInstanceOf(AssertionError.class).hasMessageContaining("migration").hasMessageContaining(invalid);
    }

    private static String xml(String body) {
        return """
                <!DOCTYPE mapper PUBLIC "-//mybatis.org//DTD Mapper 3.0//EN" "https://mybatis.org/dtd/mybatis-3-mapper.dtd">
                <mapper namespace="%s">%s</mapper>
                """.formatted(SampleMapper.class.getName(), body);
    }

    private static void check(String body) throws Exception {
        parse(xml(body));
    }

    private static void parse(String xml) throws Exception {
        MapperResources.parse(new Configuration(), SampleMapper.class, xml);
    }
}

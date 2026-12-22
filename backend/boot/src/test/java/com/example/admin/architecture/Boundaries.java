package com.example.admin.architecture;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.admin.framework.audit.annotation.OperationLog;
import com.example.admin.framework.web.WriteProtectionAspect;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

record Boundaries(String root) {
    private static final Pattern SQL = Pattern.compile(
            "org\\.apache\\.ibatis\\.annotations\\.((Select|Insert|Update|Delete)(Provider)?|SelectKey)(\\$List)?");
    private static final Set<String> CRUD = Set.of("insert", "selectById", "updateById", "deleteById");

    // MapperXmlTest disallows custom XML methods shadowing a BaseMapper name.
    private static final Set<String> FORBIDDEN_MAPPER_METHODS = Arrays.stream(BaseMapper.class.getMethods())
            .map(method -> method.getName()).filter(name -> !CRUD.contains(name)).collect(Collectors.toSet());

    Set<String> check(JavaClasses classes) {
        var failures = new TreeSet<String>();
        for (JavaClass source : classes) {
            String module = module(source);
            if (!module.isEmpty() && !knownLayer(source, module)) failures.add("layer: " + source.getName());
            for (var dependency : source.getDirectDependenciesFromSelf()) {
                JavaClass target = dependency.getTargetClass().getBaseComponentType();
                String rule = prohibitedDependency(source, target);
                if (rule != null) {
                    failures.add(rule + ": " + source.getSimpleName() + " -> " + target.getSimpleName());
                }
            }
            if (!module.isEmpty() && controller(source)) checkController(source, failures);
            checkPersistence(source, failures);
        }
        return failures;
    }

    private String prohibitedDependency(JavaClass from, JavaClass to) {
        if ((boot(to) && !boot(from)) || (boot(from) && in(to, root + ".modules", root + ".framework"))) {
            return "boot";
        }
        if (in(from, root + ".common") && (in(to, root + ".framework", root + ".modules", "org.springframework",
                "org.apache.ibatis", "org.mybatis", "com.baomidou.mybatisplus", "jakarta.persistence") || database(to))) {
            return "common";
        }
        if (in(from, root + ".framework") && in(to, root + ".modules")) return "framework";
        String module = module(from);
        if (module.isEmpty()) return null;
        if (storage(to)) return "storage";
        if (to.getName().equals(BaseMapper.class.getName()) && !in(from, module + ".mapper")
                && !serviceImplementation(from)) return "mapper-access";
        String other = module(to);
        if (other.isEmpty()) return null;
        boolean local = module.equals(other);
        if (controller(from) && !from.equals(to) && !(local && (serviceApi(to) || transferObject(to)))) {
            return "controller";
        }
        if (!local && !(serviceApi(to) || transferObject(to))) return "module";
        if (transferLayer(from, module) && in(to, other + ".domain.entity")) {
            return "entity";
        }
        if (in(from, module + ".service") && controller(to)) return "service";
        if (in(from, module + ".mapper") && (controller(to) || in(to, other + ".service"))) return "mapper";
        if (in(from, module + ".domain") && (controller(to) || in(to, other + ".service", other + ".mapper"))) {
            return "domain";
        }
        if (in(to, other + ".mapper") && !from.equals(to) && !serviceImplementation(from)) {
            return "mapper-access";
        }
        return null;
    }

    private static boolean knownLayer(JavaClass type, String module) {
        return type.getPackageName().equals(module + ".service") || transferLayer(type, module)
                || in(type, module + ".controller", module + ".service.impl", module + ".mapper", module + ".domain.entity");
    }

    private boolean serviceImplementation(JavaClass type) {
        String service = module(type) + ".service";
        // The development bootstrap is a service class in the service package itself.
        return !type.isInterface() && (type.getPackageName().equals(service) || in(type, service + ".impl"));
    }

    private boolean boot(JavaClass type) {
        return type.getPackageName().equals(root) || in(type, root + ".boot");
    }

    private String module(JavaClass type) {
        String prefix = root + ".modules.";
        String pkg = type.getPackageName();
        if (!pkg.startsWith(prefix)) return "";
        int end = pkg.indexOf('.', prefix.length());
        return end < 0 ? pkg : pkg.substring(0, end);
    }

    private static boolean in(JavaClass type, String... packages) {
        String pkg = type.getPackageName();
        return Arrays.stream(packages).anyMatch(p -> pkg.equals(p) || pkg.startsWith(p + "."));
    }

    private boolean serviceApi(JavaClass type) {
        return type.isInterface() && type.getModifiers().contains(JavaModifier.PUBLIC)
                && type.getPackageName().equals(module(type) + ".service");
    }

    private boolean transferObject(JavaClass type) {
        return type.getModifiers().contains(JavaModifier.PUBLIC) && transferLayer(type, module(type));
    }

    private static boolean transferLayer(JavaClass type, String module) {
        return in(type, module + ".domain.dto", module + ".domain.vo");
    }

    private boolean controller(JavaClass type) {
        return in(type, module(type) + ".controller") || type.isMetaAnnotatedWith(Controller.class);
    }

    private void checkController(JavaClass type, Set<String> failures) {
        if (type.isMetaAnnotatedWith(Transactional.class)) failures.add("transaction: " + type.getSimpleName());
        // A handler may adapt HTTP data and wrap a result, not call business helpers directly.
        for (var access : type.getCodeUnitAccessesFromSelf()) {
            var owner = access.getTargetOwner();
            if (serviceApi(owner) || transferObject(owner) || in(owner, "java.lang", "java.util", root + ".common.result")
                    || owner.getName().equals(root + ".framework.web.filter.TraceIdFilter")) continue;
            failures.add("business: " + type.getSimpleName() + "." + access.getOrigin().getName()
                    + " -> " + owner.getSimpleName());
        }
        for (JavaMethod method : type.getMethods()) {
            String name = type.getSimpleName() + "." + method.getName();
            if (method.isMetaAnnotatedWith(Transactional.class)) failures.add("transaction: " + name);
            if (method.getAllInvolvedRawTypes().stream().map(JavaClass::getBaseComponentType)
                    .anyMatch(t -> in(t, module(t) + ".domain.entity"))) {
                failures.add("entity: " + name);
            }
            if (!method.isMetaAnnotatedWith(RequestMapping.class)) continue;
            checkAccess(type, method, name, failures);
            if (method.getMethodCallsFromSelf().stream()
                    .noneMatch(call -> serviceApi(call.getTargetOwner()) && module(type).equals(module(call.getTargetOwner())))) {
                failures.add("delegation: " + name);
            }
        }
    }

    private void checkAccess(JavaClass type, JavaMethod method, String name, Set<String> failures) {
        if (type.getName().equals(root + ".modules.system.controller.AuthController")
                && Set.of("login", "logout", "me", "menus").contains(method.getName())) return;
        var handler = method.reflect();
        var permission = handler.getAnnotation(SaCheckPermission.class);
        if (permission == null || permission.value().length == 0 || Arrays.stream(permission.value()).anyMatch(String::isBlank)
                || type.isMetaAnnotatedWith(SaIgnore.class) || method.isMetaAnnotatedWith(SaIgnore.class)) {
            failures.add("permission: " + name);
        }
        var mapping = AnnotatedElementUtils.findMergedAnnotation(handler, RequestMapping.class);
        if (mapping.method().length == 0 || Arrays.stream(mapping.method()).anyMatch(m -> WriteProtectionAspect.protects(m.name()))) {
            var audit = handler.getAnnotation(OperationLog.class);
            if (audit == null || audit.value().isBlank()) failures.add("audit: " + name);
        }
    }

    private static boolean database(JavaClass target) {
        return in(target, "java.sql", "javax.sql", "org.springframework.jdbc", "org.mybatis.spring",
                "org.apache.ibatis.session", "org.apache.ibatis.jdbc", "org.apache.ibatis.executor");
    }

    private static boolean storage(JavaClass target) {
        return database(target) || in(target, "org.springframework.data.redis", "com.baomidou.mybatisplus.core.conditions",
                "com.baomidou.mybatisplus.extension.service", "com.baomidou.mybatisplus.spring.service",
                "com.baomidou.mybatisplus.extension.repository", "com.baomidou.mybatisplus.spring.repository",
                "com.baomidou.mybatisplus.extension.conditions", "com.baomidou.mybatisplus.extension.activerecord",
                "com.baomidou.mybatisplus.spring.activerecord", "com.baomidou.mybatisplus.core.assist",
                "com.baomidou.mybatisplus.spring.toolkit", "com.baomidou.mybatisplus.extension.toolkit")
                || target.getName().equals("com.baomidou.mybatisplus.core.toolkit.Wrappers");
    }

    private static void checkPersistence(JavaClass type, Set<String> failures) {
        for (JavaMethod method : type.getMethods()) {
            if (method.getAnnotations().stream().anyMatch(a -> SQL.matcher(a.getRawType().getName()).matches())) {
                failures.add("sql: " + type.getSimpleName() + "." + method.getName());
            }
        }
        for (var access : type.getCodeUnitAccessesFromSelf()) {
            String method = access.getTarget().getName();
            if (FORBIDDEN_MAPPER_METHODS.contains(method) && access.getTargetOwner().isAssignableTo(BaseMapper.class)) {
                failures.add("BaseMapper: " + type.getSimpleName() + "." + access.getOrigin().getName() + " -> " + method);
            }
        }
    }
}

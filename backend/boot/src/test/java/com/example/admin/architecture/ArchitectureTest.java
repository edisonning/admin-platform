package com.example.admin.architecture;

import com.example.admin.AdminApplication;
import com.example.admin.common.result.Result;
import com.example.admin.framework.cache.CacheClient;
import com.example.admin.modules.system.service.UserService;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

class ArchitectureTest {
    private static final String ROOT = "com.example.admin";

    @Test
    void productionBytecodeRespectsBoundaries() {
        JavaClasses production = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(ROOT);
        for (String area : new String[]{"common", "framework", "modules.system.controller",
                "modules.system.service", "modules.system.mapper", "modules.system.domain.entity"}) {
            assertThat(production).as(area).anyMatch(type -> type.getPackageName().startsWith(ROOT + "." + area));
        }
        assertThat(production.contain(AdminApplication.class)).isTrue();
        var bootLocation = AdminApplication.class.getProtectionDomain().getCodeSource().getLocation();
        var boot = new ClassFileImporter().importUrl(bootLocation);
        assertThat(boot).extracting(type -> type.getName()).containsExactly(AdminApplication.class.getName());
        assertThat(new Boundaries(ROOT).check(production)).isEmpty();
        slices().matching(ROOT + ".modules.(*)..").should().beFreeOfCycles().check(production);
    }

    @Test
    void productionClassesCannotEscapeRulesByChangingTheirRootPackage() {
        verifyPackages(Result.class, "common");
        verifyPackages(CacheClient.class, "framework");
        verifyPackages(UserService.class, "modules");
    }

    private static void verifyPackages(Class<?> anchor, String module) {
        var classes = new ClassFileImporter().importUrl(anchor.getProtectionDomain().getCodeSource().getLocation());
        assertThat(classes).isNotEmpty().allSatisfy(type -> {
            String prefix = ROOT + "." + module;
            String pkg = type.getPackageName();
            assertThat(pkg.equals(prefix) && !module.equals("modules") || pkg.startsWith(prefix + "."))
                    .as("%s must be inside %s", type.getName(), prefix).isTrue();
        });
    }

    @Test
    void isolatedCounterexamplesTriggerTheIntendedRules() {
        JavaClasses fixtures = new ClassFileImporter().importPackages("violations");
        assertThat(fixtures.contain(violations.modules.orders.domain.vo.OrderSummary.class)).isTrue();
        assertThat(fixtures).anyMatch(type -> type.getName().equals("violations.modules.orders.service.impl.OrderReader"));
        var failures = new Boundaries("violations").check(fixtures);
        // Exact set: public APIs, custom XML calls and the four CRUD methods must remain legal.
        assertThat(failures).containsExactlyInAnyOrder(
                "common: BadCommon -> ApplicationContext", "common: BadCommon -> DataSource",
                "boot: BadCommon -> AdminApplication", "boot: AdminApplication -> OrderMapper",
                "framework: BadFramework -> OrderService",
                "controller: BadController -> OrderEntity", "controller: BadController -> OrderMapper",
                "controller: BadController -> BadService",
                "controller: BadController -> BillingService", "business: BadController.directBusiness -> PasswordEncoder",
                "transaction: BadController", "transaction: BadController.missingDelegation",
                "delegation: BadController.missingDelegation", "permission: BadController.missingDelegation",
                "audit: BadController.missingDelegation", "entity: BadController.leakedParameter",
                "entity: BadController.leakedReturn", "service: BadService -> BadController",
                "mapper: OrderMapper -> OrderService", "mapper: OrderMapper -> BadController",
                "mapper-access: UnlayeredAccess -> OrderMapper", "mapper-access: MapperAccessApi -> OrderMapper",
                "mapper-access: GenericAccess -> BaseMapper",
                "layer: violations.modules.orders.tools.UnlayeredAccess",
                "layer: violations.modules.orders.tools.GenericAccess",
                "module: ForeignInternals -> BadService", "module: ForeignInternals -> OrderMapper",
                "module: ForeignInternals -> OrderEntity", "domain: OrderEntity -> OrderMapper",
                "entity: OrderView -> OrderEntity", "entity: OrderInput -> OrderEntity",
                "sql: OrderMapper.inline", "sql: OrderMapper.repeated", "sql: OrderMapper.provider",
                "sql: OrderMapper.repeatedProvider", "sql: OrderMapper.key",
                "storage: BadService -> RedisTemplate", "storage: BadService -> StringRedisTemplate",
                "storage: BadService -> ValueOperations", "storage: BadService -> JdbcTemplate",
                "storage: BadService -> SqlSession", "storage: BadService -> QueryWrapper",
                "storage: BadService -> IService", "BaseMapper: BadService.forbidden -> selectCount",
                "BaseMapper: BadService.reference -> selectByIds");
        var cycles = slices().matching("violations.modules.(*)..").should().beFreeOfCycles().evaluate(fixtures);
        assertThat(cycles.getFailureReport().getDetails()).anySatisfy(message ->
                assertThat(message).contains("Cycle detected", "billing", "orders"));
    }
}

package com.stellar.arch;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * 架构守卫（A28）：构建期强制模块依赖边界，防止历史环与穿透复发。
 * <ul>
 *   <li>infra 为被依赖的公共层，禁止反向依赖任何特性模块（ai/memos/system/tts/game/monitor/dashboard）。</li>
 *   <li>mapper 只许本模块访问：特性模块之间禁止穿透对方 mapper 层（service 层互调是允许的协作路径）。</li>
 *   <li>config 是组装根（启动期数据初始化等），豁免于 mapper 规则。</li>
 * </ul>
 */
@AnalyzeClasses(packages = "com.stellar", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureGuardTest {

    private static final String[] FEATURE_MODULES = {
            "com.stellar.ai..", "com.stellar.memos..", "com.stellar.system..",
            "com.stellar.tts..", "com.stellar.game..", "com.stellar.monitor..",
            "com.stellar.dashboard..", "com.stellar.shop.."};

    @ArchTest
    static final ArchRule infraMustNotDependOnFeatures = noClasses()
            .that().resideInAPackage("com.stellar.infra..")
            .should().dependOnClassesThat().resideInAnyPackage(FEATURE_MODULES);

    /** 每个特性模块的 mapper 只许本模块（及组装根 config）访问，跨模块协作必须走 service 层。 */
    @ArchTest
    static final ArchRule aiMapperOnlyOwnModule = onlyOwnModuleMayUse("com.stellar.ai.mapper..", "com.stellar.ai..");

    @ArchTest
    static final ArchRule memosMapperOnlyOwnModule = onlyOwnModuleMayUse("com.stellar.memos.mapper..", "com.stellar.memos..");

    @ArchTest
    static final ArchRule systemMapperOnlyOwnModule = onlyOwnModuleMayUse("com.stellar.system.mapper..", "com.stellar.system..");

    @ArchTest
    static final ArchRule ttsMapperOnlyOwnModule = onlyOwnModuleMayUse("com.stellar.tts.mapper..", "com.stellar.tts..");

    @ArchTest
    static final ArchRule gameMapperOnlyOwnModule = onlyOwnModuleMayUse("com.stellar.game.mapper..", "com.stellar.game..");

    @ArchTest
    static final ArchRule shopMapperOnlyOwnModule = onlyOwnModuleMayUse("com.stellar.shop.mapper..", "com.stellar.shop..");

    private static ArchRule onlyOwnModuleMayUse(String mapperPackage, String ownModulePackage) {
        return noClasses()
                .that().resideOutsideOfPackages(ownModulePackage, "com.stellar.config..")
                .should().dependOnClassesThat().resideInAPackage(mapperPackage);
    }

    @ArchTest
    static final ArchRule modulesShouldBeCycleFree = slices()
            .matching("com.stellar.(*)..").should().beFreeOfCycles();
}

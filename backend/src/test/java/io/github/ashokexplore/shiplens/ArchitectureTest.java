package io.github.ashokexplore.shiplens;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Enforces the architecture the Phase 1 review describes, so it cannot erode silently:
 * {@code portfolio <- scanning <- analytics <- intelligence}, with {@code shared}
 * below all of them.
 */
@AnalyzeClasses(packages = "io.github.ashokexplore.shiplens", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String ROOT = "io.github.ashokexplore.shiplens";

    @ArchTest
    static final ArchRule contextsDependOnlyOnEarlierContexts = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .layer("portfolio").definedBy(ROOT + ".portfolio..")
            .layer("scanning").definedBy(ROOT + ".scanning..")
            .layer("analytics").definedBy(ROOT + ".analytics..")
            .layer("intelligence").definedBy(ROOT + ".intelligence..")
            .whereLayer("intelligence").mayNotBeAccessedByAnyLayer()
            .whereLayer("analytics").mayOnlyBeAccessedByLayers("intelligence")
            .whereLayer("scanning").mayOnlyBeAccessedByLayers("analytics", "intelligence")
            .whereLayer("portfolio").mayOnlyBeAccessedByLayers("scanning", "analytics", "intelligence");

    @ArchTest
    static final ArchRule sharedKernelKnowsNoContext = noClasses()
            .that().resideInAPackage(ROOT + ".shared..")
            .should().dependOnClassesThat().resideInAnyPackage(ROOT + ".portfolio..", ROOT + ".scanning..",
                    ROOT + ".analytics..", ROOT + ".intelligence..");

    @ArchTest
    static final ArchRule jgitIsConfinedToTheScanningInfrastructure = noClasses()
            .that().resideOutsideOfPackage(ROOT + ".scanning.infrastructure..")
            .should().dependOnClassesThat().resideInAPackage("org.eclipse.jgit..");

    @ArchTest
    static final ArchRule domainDoesNotDependOnOuterLayers = noClasses()
            .that().resideInAPackage(ROOT + "..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(ROOT + "..api..", ROOT + "..application..",
                    ROOT + "..infrastructure..", ROOT + "..persistence..");

    @ArchTest
    static final ArchRule controllersGoThroughApplicationServices = noClasses()
            .that().resideInAPackage(ROOT + "..api..")
            .should().dependOnClassesThat().resideInAnyPackage(ROOT + "..persistence..",
                    ROOT + "..infrastructure..");

    @ArchTest
    static final ArchRule applicationLayerDoesNotDependOnApiOrInfrastructure = noClasses()
            .that().resideInAPackage(ROOT + "..application..")
            .should().dependOnClassesThat().resideInAnyPackage(ROOT + "..api..", ROOT + "..infrastructure..");
}

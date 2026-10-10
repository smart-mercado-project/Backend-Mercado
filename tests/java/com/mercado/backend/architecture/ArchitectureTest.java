package com.mercado.backend.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Dependency rules from AGENTS.md: layers inside features and the external-catalog boundary. */
@AnalyzeClasses(
    packages = "com.mercado.backend",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {
  @ArchTest
  static final ArchRule coreDoesNotDependOnIntegrations =
      noClasses()
          .that()
          .resideOutsideOfPackage("..integration..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..integration..");

  @ArchTest
  static final ArchRule integrationsUseOnlyPortsAndApplicationServices =
      noClasses()
          .that()
          .resideInAPackage("..integration..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..api..", "..repository..")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule modelIsIndependentOfOuterLayers =
      noClasses()
          .that()
          .resideInAPackage("..model..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..api..", "..application..", "..repository..");

  @ArchTest
  static final ArchRule controllersDoNotUseRepositories =
      noClasses()
          .that()
          .resideInAPackage("..api..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..repository..");
}

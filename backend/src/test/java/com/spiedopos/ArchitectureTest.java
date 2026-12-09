package com.spiedopos;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

class ArchitectureTest {
  @Test
  void migratedCoreDoesNotDependOnFrameworksOrAdapters() {
    var classes =
        new ClassFileImporter()
            .importPackages(
                "com.spiedopos.identity",
                "com.spiedopos.catalog",
                "com.spiedopos.purchasing",
                "com.spiedopos.analytics.domain.dashboard",
                "com.spiedopos.inventory.domain.reference",
                "com.spiedopos.inventory.application.reference",
                "com.spiedopos.inventory.domain.stock",
                "com.spiedopos.sales.domain.counter",
                "com.spiedopos.sales.application.counter",
                "com.spiedopos.media");
    noClasses()
        .that()
        .resideInAnyPackage("..domain..", "..application..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage("..infrastructure..", "org.springframework..", "jakarta.persistence..")
        .check(classes);
  }

  @Test
  void catalogAndIngredientsUseOnlyPublicContractsOfOtherModules() {
    var classes =
        new ClassFileImporter()
            .importPackages(
                "com.spiedopos.catalog",
                "com.spiedopos.inventory.infrastructure.reference",
                "com.spiedopos.media");
    noClasses()
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "com.spiedopos.identity.application..",
            "com.spiedopos.identity.domain..",
            "com.spiedopos.identity.infrastructure..")
        .check(classes);
    noClasses()
        .that()
        .resideInAPackage("com.spiedopos.catalog..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "com.spiedopos.inventory.infrastructure..",
            "com.spiedopos.inventory.application..",
            "com.spiedopos.inventory.domain..")
        .check(classes);
  }

  @Test
  void counterFlowUsesOnlyPublicContractsAcrossModules() {
    String[] modules = {
      "sales",
      "cash",
      "payments",
      "printing",
      "inventory",
      "analytics",
      "identity",
      "purchasing",
      "catalog",
      "expenses"
    };
    var classes =
        new ClassFileImporter()
            .importPackages(
                "com.spiedopos.sales.infrastructure.counter",
                "com.spiedopos.purchasing.infrastructure.receiving",
                "com.spiedopos.cash.infrastructure.counter",
                "com.spiedopos.payments.infrastructure.counter",
                "com.spiedopos.printing.infrastructure.browser",
                "com.spiedopos.inventory.infrastructure.stock",
                "com.spiedopos.analytics.infrastructure.counter",
                "com.spiedopos.analytics.infrastructure.dashboard",
                "com.spiedopos.expenses.infrastructure.recording",
                "com.spiedopos.identity.infrastructure.persistence");
    for (String caller : modules)
      for (String callee : modules) {
        if (caller.equals(callee)) continue;
        noClasses()
            .that()
            .resideInAPackage("com.spiedopos." + caller + "..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                "com.spiedopos." + callee + ".infrastructure..",
                "com.spiedopos." + callee + ".application..",
                "com.spiedopos." + callee + ".domain..")
            .allowEmptyShould(true)
            .check(classes);
      }
  }

  @Test
  void cashOwnsItsTreasuryLedgerWithoutDependingBackOnPayments() {
    var classes = new ClassFileImporter().importPackages("com.spiedopos.cash");
    noClasses()
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage("com.spiedopos.payments..")
        .check(classes);
  }
}

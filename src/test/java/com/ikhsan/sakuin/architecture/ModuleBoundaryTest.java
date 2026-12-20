package com.ikhsan.sakuin.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import org.junit.jupiter.api.DisplayName;

import com.ikhsan.sakuin.audit.controller.AuditAdminController;
import com.ikhsan.sakuin.audit.service.AuditService;
import com.ikhsan.sakuin.auth.security.JwtAuthenticationFilter;
import com.ikhsan.sakuin.auth.service.AuthService;
import com.ikhsan.sakuin.auth.session.annotation.SessionActivity;
import com.ikhsan.sakuin.auth.session.interceptor.SessionActivityInterceptor;
import com.ikhsan.sakuin.auth.session.service.SessionService;
import com.ikhsan.sakuin.common.config.SecurityConfig;
import com.ikhsan.sakuin.common.config.WebMvcConfig;
import com.ikhsan.sakuin.ledger.service.LedgerService;
import com.ikhsan.sakuin.notification.controller.NotificationController;
import com.ikhsan.sakuin.notification.service.NotificationService;
import com.ikhsan.sakuin.outbox.service.OutboxService;
import com.ikhsan.sakuin.reconciliation.controller.ReconciliationAdminController;
import com.ikhsan.sakuin.reconciliation.service.ReconciliationService;
import com.ikhsan.sakuin.risk.service.RiskService;
import com.ikhsan.sakuin.transaction.service.TransactionService;
import com.ikhsan.sakuin.user.controller.UserController;
import com.ikhsan.sakuin.user.entity.UserEntity;
import com.ikhsan.sakuin.user.service.UserService;
import com.ikhsan.sakuin.wallet.controller.WalletController;
import com.ikhsan.sakuin.wallet.entity.WalletEntity;
import com.ikhsan.sakuin.wallet.service.WalletService;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@DisplayName("Arsitektur: Penegakan Boundary Modular Monolith")
@AnalyzeClasses(packages = "com.ikhsan.sakuin", importOptions = {
        ImportOption.DoNotIncludeTests.class
})
public class ModuleBoundaryTest {

    // ── 1. Controller tidak boleh memanggil Repo langsung ────────────────────

    @ArchTest
    public static final ArchRule controllers_shouldNotDependOnRepositories =
            noClasses()
                    .that().resideInAPackage("..controller..")
                    .should().dependOnClassesThat().resideInAPackage("..repo..")
                    .because("Controller tidak boleh memanggil Repo secara langsung; semua akses data harus lewat service.");

    // ── 2. Akses antar-modul hanya melalui interface (I*) dan DTO ─────────────

    @ArchTest
    public static final ArchRule walletServiceImplementation_shouldNotBeAccessedByOtherModules =
            noClasses()
                    .that().resideOutsideOfPackage("..wallet..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(WalletService.class.getName())
                    .because("Modul lain tidak boleh bergantung pada kelas konkret WalletService; gunakan interface IWallet.");

    @ArchTest
    public static final ArchRule userServiceImplementation_shouldNotBeAccessedByOtherModules =
            noClasses()
                    .that().resideOutsideOfPackage("..user..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(UserService.class.getName())
                    .because("Modul lain tidak boleh bergantung pada kelas konkret UserService; gunakan interface IUser.");

    @ArchTest
    public static final ArchRule authServiceImplementation_shouldNotBeAccessedByOtherModules =
            noClasses()
                    .that().resideOutsideOfPackage("..auth..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(AuthService.class.getName())
                    .because("Modul lain tidak boleh bergantung pada kelas konkret AuthService; gunakan interface IAuth.");

    @ArchTest
    public static final ArchRule sessionServiceImplementation_shouldNotBeAccessedByOtherModules =
            noClasses()
                    .that().resideOutsideOfPackage("..auth..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(SessionService.class.getName())
                    .because("Modul lain tidak boleh bergantung pada kelas konkret SessionService; gunakan interface ISession.");

    @ArchTest
    public static final ArchRule ledgerServiceImplementation_shouldNotBeAccessedByOtherModules =
            noClasses()
                    .that().resideOutsideOfPackage("..ledger..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(LedgerService.class.getName())
                    .because("Modul lain tidak boleh bergantung pada kelas konkret LedgerService; gunakan interface ILedger.");

    @ArchTest
    public static final ArchRule transactionServiceImplementation_shouldNotBeAccessedByOtherModules =
            noClasses()
                    .that().resideOutsideOfPackage("..transaction..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(TransactionService.class.getName())
                    .because("Modul lain tidak boleh bergantung pada kelas konkret TransactionService; gunakan interface ITransaction.");

    @ArchTest
    public static final ArchRule riskServiceImplementation_shouldNotBeAccessedByOtherModules =
            noClasses()
                    .that().resideOutsideOfPackage("..risk..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(RiskService.class.getName())
                    .because("Modul lain tidak boleh bergantung pada kelas konkret RiskService; gunakan interface IRisk.");

    @ArchTest
    public static final ArchRule outboxServiceImplementation_shouldNotBeAccessedByOtherModules =
            noClasses()
                    .that().resideOutsideOfPackage("..outbox..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(OutboxService.class.getName())
                    .because("Modul lain tidak boleh bergantung pada kelas konkret OutboxService; gunakan interface IOutbox.");

    @ArchTest
    public static final ArchRule notificationServiceImplementation_shouldNotBeAccessedByOtherModules =
            noClasses()
                    .that().resideOutsideOfPackage("..notification..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(NotificationService.class.getName())
                    .because("Modul lain tidak boleh bergantung pada kelas konkret NotificationService; gunakan interface INotification.");

    @ArchTest
    public static final ArchRule notificationModule_shouldNotDependOnTransactionModule =
            noClasses()
                    .that().resideInAPackage("..notification..")
                    .should().dependOnClassesThat().resideInAPackage("com.ikhsan.sakuin.transaction..")
                    .because("Modul notification hanya boleh mendengarkan kontrak event di outbox.event, bukan bergantung ke transaction.");

    @ArchTest
    public static final ArchRule auditServiceImplementation_shouldNotBeAccessedByOtherModules =
            noClasses()
                    .that().resideOutsideOfPackage("..audit..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(AuditService.class.getName())
                    .because("Modul lain tidak boleh bergantung pada kelas konkret AuditService; gunakan interface IAudit.");

    @ArchTest
    public static final ArchRule reconciliationServiceImplementation_shouldNotBeAccessedByOtherModules =
            noClasses()
                    .that().resideOutsideOfPackage("..reconciliation..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(ReconciliationService.class.getName())
                    .because("Modul lain tidak boleh bergantung pada kelas konkret ReconciliationService; gunakan interface IReconciliation.");

    // ── 3. Repo hanya diakses internal modul masing-masing ───────────────────

    @ArchTest
    public static final ArchRule walletRepository_shouldOnlyBeAccessedWithinWalletModule =
            classes()
                    .that().resideInAPackage("..wallet.repo..")
                    .should().onlyBeAccessed().byAnyPackage("..wallet..")
                    .because("WalletRepository hanya boleh diakses di dalam modul wallet.");

    @ArchTest
    public static final ArchRule sessionRepository_shouldOnlyBeAccessedWithinAuthModule =
            classes()
                    .that().haveSimpleName("SessionRepository")
                    .should().onlyBeAccessed().byAnyPackage("..auth..")
                    .because("SessionRepository hanya boleh diakses di dalam modul auth.");

    @ArchTest
    public static final ArchRule transactionRepository_shouldOnlyBeAccessedWithinTransactionModule =
            classes()
                    .that().haveSimpleName("TransactionRepository")
                    .should().onlyBeAccessed().byAnyPackage("..transaction..")
                    .because("TransactionRepository hanya boleh diakses di dalam modul transaction.");

    @ArchTest
    public static final ArchRule ledgerRepository_shouldOnlyBeAccessedWithinLedgerModule =
            classes()
                    .that().resideInAPackage("..ledger.repo..")
                    .should().onlyBeAccessed().byAnyPackage("..ledger..")
                    .because("Repository ledger hanya boleh diakses di dalam modul ledger.");

    @ArchTest
    public static final ArchRule outboxRepository_shouldOnlyBeAccessedWithinOutboxModule =
            classes()
                    .that().resideInAPackage("..outbox.repo..")
                    .should().onlyBeAccessed().byAnyPackage("..outbox..")
                    .because("Repository outbox hanya boleh diakses di dalam modul outbox.");

    @ArchTest
    public static final ArchRule notificationRepository_shouldOnlyBeAccessedWithinNotificationModule =
            classes()
                    .that().resideInAPackage("..notification.repo..")
                    .should().onlyBeAccessed().byAnyPackage("..notification..")
                    .because("Repository notification hanya boleh diakses di dalam modul notification.");

    @ArchTest
    public static final ArchRule auditRepository_shouldOnlyBeAccessedWithinAuditModule =
            classes()
                    .that().resideInAPackage("..audit.repo..")
                    .should().onlyBeAccessed().byAnyPackage("..audit..")
                    .because("Repository audit hanya boleh diakses di dalam modul audit.");

    @ArchTest
    public static final ArchRule reconciliationRepository_shouldOnlyBeAccessedWithinReconciliationModule =
            classes()
                    .that().resideInAPackage("..reconciliation.repo..")
                    .should().onlyBeAccessed().byAnyPackage("..reconciliation..")
                    .because("Repository reconciliation hanya boleh diakses di dalam modul reconciliation.");

    @ArchTest
    public static final ArchRule userRepository_shouldOnlyBeAccessedByUserModuleAndAuth =
            classes()
                    .that().resideInAPackage("..user.repo..")
                    .should().onlyBeAccessed().byAnyPackage(
                            "..user..",
                            // Pengecualian terdaftar: AuthService mengakses UserRepository untuk otentikasi/registrasi
                            "..auth.service..")
                    .because("UserRepository hanya boleh diakses modul user, dengan pengecualian AuthService.");

    // ── 4. Entity hanya diakses internal modul (dengan pengecualian JPA) ──────

    @ArchTest
    public static final ArchRule walletEntity_shouldOnlyBeAccessedByAuthorizedModules =
            classes()
                    .that().resideInAPackage("..wallet.entity..")
                    .should().onlyBeAccessed().byAnyPackage(
                            "..wallet..",
                            // Pengecualian JPA terdokumentasi: relasi JPA ke WalletEntity
                            "..user.entity..",
                            "..transaction..")
                    .because("WalletEntity hanya diakses internal wallet, dengan pengecualian relasi JPA.");

    @ArchTest
    public static final ArchRule sessionEntity_shouldOnlyBeAccessedWithinAuthModule =
            classes()
                    .that().resideInAPackage("..auth.session.entity..")
                    .and().haveSimpleName("SessionEntity")
                    .should().onlyBeAccessed().byAnyPackage("..auth..")
                    .because("SessionEntity hanya boleh diakses di dalam modul auth.");

    @ArchTest
    public static final ArchRule userEntity_shouldOnlyBeAccessedByAuthorizedModules =
            classes()
                    .that().resideInAPackage("..user.entity..")
                    .should().onlyBeAccessed().byAnyPackage(
                            "..user..",
                            // Pengecualian JPA terdokumentasi: relasi UserEntity di wallet dan session/auth
                            "..wallet..",
                            "..auth..")
                    .because("UserEntity adalah internal user; pengecualian relasi JPA di wallet dan auth.session.");

    // ── 5. Siklus dependensi antar-paket modul ────────────────────────────────

    @ArchTest
    public static final ArchRule noCyclicDependenciesBetweenFeatureModules =
            slices().matching("com.ikhsan.sakuin.(*)..")
                    .should().beFreeOfCycles()
                    // Pengecualian konfigurasi infrastruktur web/security di common:
                    .ignoreDependency(SecurityConfig.class, JwtAuthenticationFilter.class)
                    .ignoreDependency(WebMvcConfig.class, SessionActivityInterceptor.class)
                    // Pengecualian anotasi @SessionActivity lintas controller:
                    .ignoreDependency(UserController.class, SessionActivity.class)
                    .ignoreDependency(WalletController.class, SessionActivity.class)
                    .ignoreDependency(NotificationController.class, SessionActivity.class)
                    .ignoreDependency(AuditAdminController.class, SessionActivity.class)
                    .ignoreDependency(ReconciliationAdminController.class, SessionActivity.class)
                    // Pengecualian relasi JPA UserEntity <-> WalletEntity (utang teknis terdokumentasi):
                    .ignoreDependency(UserEntity.class, WalletEntity.class)
                    .because("Tidak boleh ada dependensi melingkar (cyclic dependencies) antar-modul di luar pengecualian yang dicatat.");
}

package com.example.AI_microservices.service;

import com.example.AI_microservices.repository.IngestedDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Seeds a small, realistic ACME Cloud knowledge base on first start so the deployed demo
 * can answer grounded questions immediately. Disable with SEED_DEMO_DATA=false.
 */
@Component
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private record SeedDocument(String sourceId, String content) {}

    private static final List<SeedDocument> DOCUMENTS = List.of(
            new SeedDocument("refund-policy.md", """
                    ACME Cloud Refund Policy
                    Customers may request a full refund within 14 days of the initial purchase or a renewal.
                    Approved refunds are returned to the original payment method within 5-7 business days.
                    Annual plans cancelled after the 14-day window are not refunded for the current term,
                    but the account stays active until the end of the paid period.
                    Enterprise customers with a signed order form should contact their account manager;
                    custom refund terms in that order form override this policy.
                    To request a refund, email billing@acmecloud.example with the invoice number.
                    """),
            new SeedDocument("plans-and-pricing.md", """
                    ACME Cloud Plans and Pricing
                    Starter: $19 per user per month. Includes 10 GB storage, 5 team members, and email support.
                    Growth: $49 per user per month. Includes 100 GB storage, 25 team members, SSO,
                    audit logs, and 24/7 support with a 1-hour response target for P1 incidents.
                    Enterprise: custom pricing. Includes unlimited storage, unlimited team members,
                    dedicated success manager, 99.95% uptime SLA, and a 15-minute response target for P1 incidents.
                    Annual billing saves 20% on the Starter and Growth plans.
                    """),
            new SeedDocument("security-and-data.md", """
                    ACME Cloud Security and Data Handling
                    Customer data is encrypted in transit with TLS 1.3 and at rest with AES-256.
                    A SOC 2 Type II report is available to customers under NDA.
                    Backups run every 6 hours and are retained for 30 days.
                    Customers can choose to store data in the us-east or eu-central region.
                    When an account is deleted, customer data is permanently erased within 30 days.
                    ACME Cloud does not sell customer data and does not use customer documents to train models.
                    """),
            new SeedDocument("support-runbook.md", """
                    ACME Cloud Support Runbook
                    Severity 1 (service unavailable): first response within 1 hour on Growth and 15 minutes on Enterprise.
                    Severity 2 (major feature impaired): first response within 4 business hours.
                    Severity 3 (general questions): first response within 1 business day.
                    Status updates for open incidents are posted every 60 minutes until mitigation.
                    To escalate an incident, reply to the support ticket with the word ESCALATE or call the on-call line.
                    """)
    );

    private final DocumentIngestionService documentIngestionService;
    private final IngestedDocumentRepository catalogRepository;
    private final boolean seedEnabled;
    private final String seedUsername;

    public DemoDataSeeder(DocumentIngestionService documentIngestionService,
                          IngestedDocumentRepository catalogRepository,
                          @Value("${app.seed-demo-data:true}") boolean seedEnabled,
                          @Value("${app.demo-username:system}") String seedUsername) {
        this.documentIngestionService = documentIngestionService;
        this.catalogRepository = catalogRepository;
        this.seedEnabled = seedEnabled;
        this.seedUsername = seedUsername;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!seedEnabled) {
            return;
        }
        if (catalogRepository.count() > 0) {
            log.info("Knowledge base already has {} document(s); skipping demo seed.", catalogRepository.count());
            return;
        }
        log.info("Seeding demo knowledge base...");
        for (SeedDocument document : DOCUMENTS) {
            try {
                documentIngestionService.ingest(document.content(), document.sourceId(), seedUsername);
            } catch (Exception e) {
                log.warn("Failed to seed demo document '{}': {}", document.sourceId(), e.getMessage());
            }
        }
        log.info("Demo knowledge base ready with {} document(s).", catalogRepository.count());
    }
}

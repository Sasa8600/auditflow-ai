package com.auditflow.worker.adapter.out.mongo;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.auditflow.worker.application.port.out.InvoiceStore;
import com.auditflow.worker.domain.invoice.ComplianceFinding;
import com.auditflow.worker.domain.invoice.ExtractionSource;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.InvoiceLine;
import com.auditflow.worker.domain.invoice.Party;
import com.auditflow.worker.domain.invoice.Severity;
import com.auditflow.worker.domain.invoice.StoredInvoice;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/**
 * Collections {@code invoices} and {@code compliance_findings} (data-model.md). One invoice per
 * document: {@code invoices._id = documentId}, so saving again replaces it (idempotent retries).
 * Amounts are stored as {@code Decimal128} so P4 aggregations can sum them exactly.
 */
@Component
class MongoInvoiceStore implements InvoiceStore {

    static final String INVOICES = "invoices";
    static final String FINDINGS = "compliance_findings";

    private final MongoTemplate mongo;
    private final Clock clock;

    MongoInvoiceStore(MongoTemplate mongo, Clock clock) {
        this.mongo = mongo;
        this.clock = clock;
        createIndexes();
    }

    private void createIndexes() {
        var invoices = mongo.indexOps(INVOICES);
        invoices.createIndex(new Index().on("tenantId", Sort.Direction.ASC).on("issueDate", Sort.Direction.DESC));
        invoices.createIndex(
                new Index().on("tenantId", Sort.Direction.ASC).on("supplier.vatNumber", Sort.Direction.ASC));
        mongo.indexOps(FINDINGS).createIndex(new Index().on("documentId", Sort.Direction.ASC));
    }

    @Override
    public String save(String tenantId, String documentId, Invoice invoice, List<ComplianceFinding> findings) {
        Instant now = clock.instant();
        mongo.save(toDocument(tenantId, documentId, invoice, now), INVOICES);

        mongo.remove(query(where("documentId").is(documentId)), FINDINGS);
        List<Document> rows = new ArrayList<>();
        for (int i = 0; i < findings.size(); i++) {
            ComplianceFinding f = findings.get(i);
            rows.add(new Document("_id", documentId + ":" + i)
                    .append("tenantId", tenantId)
                    .append("documentId", documentId)
                    .append("invoiceId", documentId)
                    .append("ruleId", f.ruleId())
                    .append("severity", f.severity().name())
                    .append("field", f.field())
                    .append("explanation", f.explanation())
                    .append("citations", List.of())
                    .append("createdAt", Date.from(now)));
        }
        if (!rows.isEmpty()) {
            mongo.insert(rows, FINDINGS);
        }
        return documentId;
    }

    @Override
    public Optional<StoredInvoice> find(String documentId) {
        Document doc = mongo.findOne(query(where("_id").is(documentId)), Document.class, INVOICES);
        if (doc == null) {
            return Optional.empty();
        }
        List<ComplianceFinding> findings =
                mongo
                        .find(query(where("documentId").is(documentId)).with(Sort.by("_id")), Document.class, FINDINGS)
                        .stream()
                        .map(f -> new ComplianceFinding(
                                f.getString("ruleId"),
                                Severity.valueOf(f.getString("severity")),
                                f.getString("field"),
                                f.getString("explanation")))
                        .toList();
        return Optional.of(new StoredInvoice(fromDocument(doc), findings));
    }

    static Invoice fromDocument(Document doc) {
        List<InvoiceLine> lines = doc.getList("lines", Document.class, List.of()).stream()
                .map(l -> new InvoiceLine(
                        l.getInteger("lineNumber", 0),
                        l.getString("description"),
                        decimal(l, "quantity"),
                        decimal(l, "unitPrice"),
                        decimal(l, "netAmount"),
                        decimal(l, "vatRate")))
                .toList();
        Date issueDate = doc.getDate("issueDate");
        Number confidence = doc.get("extractionConfidence", Number.class);
        return new Invoice(
                doc.getString("invoiceNumber"),
                doc.getString("documentType"),
                issueDate == null ? null : LocalDate.ofInstant(issueDate.toInstant(), ZoneOffset.UTC),
                doc.getString("currency"),
                party(doc.get("supplier", Document.class)),
                party(doc.get("customer", Document.class)),
                lines,
                decimal(doc, "totalNet"),
                decimal(doc, "totalVat"),
                decimal(doc, "totalGross"),
                ExtractionSource.valueOf(doc.getString("source")),
                confidence == null ? 0.0 : confidence.doubleValue());
    }

    private static Party party(Document doc) {
        return doc == null
                ? null
                : new Party(
                        doc.getString("name"),
                        doc.getString("vatNumber"),
                        doc.getString("taxCode"),
                        doc.getString("country"));
    }

    private static BigDecimal decimal(Document doc, String field) {
        Object value = doc.get(field);
        return switch (value) {
            case Decimal128 d -> d.bigDecimalValue();
            case Number n -> new BigDecimal(n.toString());
            case null, default -> null;
        };
    }

    static Document toDocument(String tenantId, String documentId, Invoice invoice, Instant now) {
        List<Document> lines =
                invoice.lines().stream().map(MongoInvoiceStore::line).toList();
        return new Document("_id", documentId)
                .append("documentId", documentId)
                .append("tenantId", tenantId)
                .append("invoiceNumber", invoice.invoiceNumber())
                .append("documentType", invoice.documentType())
                .append("issueDate", date(invoice.issueDate()))
                .append("currency", invoice.currency())
                .append("supplier", party(invoice.supplier()))
                .append("customer", party(invoice.customer()))
                .append("lines", lines)
                .append("totalNet", decimal(invoice.totalNet()))
                .append("totalVat", decimal(invoice.totalVat()))
                .append("totalGross", decimal(invoice.totalGross()))
                .append("source", invoice.source().name())
                .append("extractionConfidence", invoice.confidence())
                .append("updatedAt", Date.from(now));
    }

    private static Document line(InvoiceLine line) {
        return new Document("lineNumber", line.lineNumber())
                .append("description", line.description())
                .append("quantity", decimal(line.quantity()))
                .append("unitPrice", decimal(line.unitPrice()))
                .append("netAmount", decimal(line.netAmount()))
                .append("vatRate", decimal(line.vatRate()));
    }

    private static Document party(Party party) {
        if (party == null) {
            return null;
        }
        return new Document("name", party.name())
                .append("vatNumber", party.vatNumber())
                .append("taxCode", party.taxCode())
                .append("country", party.country());
    }

    private static Decimal128 decimal(BigDecimal value) {
        return value == null ? null : new Decimal128(value);
    }

    private static Date date(LocalDate value) {
        return value == null
                ? null
                : Date.from(value.atStartOfDay(ZoneOffset.UTC).toInstant());
    }
}

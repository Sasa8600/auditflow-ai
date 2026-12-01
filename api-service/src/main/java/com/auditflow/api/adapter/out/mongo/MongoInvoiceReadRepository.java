package com.auditflow.api.adapter.out.mongo;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.auditflow.api.application.port.out.InvoiceReadRepository;
import com.auditflow.api.domain.invoice.Finding;
import com.auditflow.api.domain.invoice.InvoiceFilter;
import com.auditflow.api.domain.invoice.InvoiceSummary;
import com.auditflow.api.domain.invoice.SpendBucket;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.Decimal128;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * Read side of {@code invoices} / {@code compliance_findings} (written by ingest-worker). Every
 * query starts with {@code tenantId}. Aggregations sum {@code Decimal128}, so totals are exact.
 */
@Component
class MongoInvoiceReadRepository implements InvoiceReadRepository {

    static final String INVOICES = "invoices";
    static final String FINDINGS = "compliance_findings";

    private final MongoTemplate mongo;

    MongoInvoiceReadRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public List<InvoiceSummary> find(String tenantId, InvoiceFilter filter) {
        List<Criteria> all = new ArrayList<>();
        all.add(where("tenantId").is(tenantId));
        if (filter.from() != null) {
            all.add(where("issueDate").gte(date(filter.from())));
        }
        if (filter.to() != null) {
            all.add(where("issueDate").lte(date(filter.to())));
        }
        if (filter.invoiceNumber() != null) {
            all.add(where("invoiceNumber").is(filter.invoiceNumber()));
        }
        if (filter.supplier() != null && !filter.supplier().isBlank()) {
            String s = filter.supplier().strip();
            all.add(new Criteria()
                    .orOperator(
                            where("supplier.name").regex(Pattern.compile(Pattern.quote(s), Pattern.CASE_INSENSITIVE)),
                            where("supplier.vatNumber").is(s)));
        }
        Criteria c = new Criteria().andOperator(all);
        Query q = query(c).with(Sort.by(Sort.Direction.DESC, "issueDate")).limit(filter.limit());
        return mongo.find(q, Document.class, INVOICES).stream()
                .map(MongoInvoiceReadRepository::summary)
                .toList();
    }

    @Override
    public Optional<InvoiceSummary> findById(String tenantId, String documentId) {
        return Optional.ofNullable(mongo.findOne(
                        query(where("_id").is(documentId).and("tenantId").is(tenantId)), Document.class, INVOICES))
                .map(MongoInvoiceReadRepository::summary);
    }

    @Override
    public List<Finding> findings(String tenantId, String documentId) {
        return mongo
                .find(
                        query(where("tenantId").is(tenantId).and("documentId").is(documentId))
                                .with(Sort.by("_id")),
                        Document.class,
                        FINDINGS)
                .stream()
                .map(f -> new Finding(
                        f.getString("documentId"),
                        f.getString("ruleId"),
                        f.getString("severity"),
                        f.getString("field"),
                        f.getString("explanation")))
                .toList();
    }

    @Override
    public List<SpendBucket> spendByMonth(String tenantId, LocalDate from, LocalDate to) {
        Document month = new Document("$dateToString", new Document("format", "%Y-%m").append("date", "$issueDate"));
        return aggregate(tenantId, from, to, month, new Document("_id.key", 1), 240);
    }

    @Override
    public List<SpendBucket> spendBySupplier(String tenantId, LocalDate from, LocalDate to, int limit) {
        return aggregate(tenantId, from, to, "$supplier.name", new Document("totalGross", -1), limit);
    }

    private List<SpendBucket> aggregate(
            String tenantId, LocalDate from, LocalDate to, Object groupKey, Document sort, int limit) {
        List<Bson> pipeline = List.of(
                new Document(
                        "$match",
                        new Document("tenantId", tenantId)
                                .append("issueDate", new Document("$gte", date(from)).append("$lte", date(to)))),
                new Document(
                        "$group",
                        new Document("_id", new Document("key", groupKey).append("currency", "$currency"))
                                .append("invoices", new Document("$sum", 1))
                                .append("totalNet", new Document("$sum", "$totalNet"))
                                .append("totalVat", new Document("$sum", "$totalVat"))
                                .append("totalGross", new Document("$sum", "$totalGross"))),
                new Document("$sort", sort),
                new Document("$limit", limit));
        List<SpendBucket> buckets = new ArrayList<>();
        for (Document d : mongo.getCollection(INVOICES).aggregate(pipeline)) {
            Document id = d.get("_id", Document.class);
            buckets.add(new SpendBucket(
                    String.valueOf(id.get("key")),
                    id.getString("currency"),
                    ((Number) d.get("invoices")).longValue(),
                    decimal(d.get("totalNet")),
                    decimal(d.get("totalVat")),
                    decimal(d.get("totalGross"))));
        }
        return buckets;
    }

    static InvoiceSummary summary(Document d) {
        Document supplier = d.get("supplier", Document.class);
        Document customer = d.get("customer", Document.class);
        Date issue = d.getDate("issueDate");
        Number confidence = d.get("extractionConfidence", Number.class);
        return new InvoiceSummary(
                d.getString("_id"),
                d.getString("invoiceNumber"),
                issue == null ? null : LocalDate.ofInstant(issue.toInstant(), ZoneOffset.UTC),
                supplier == null ? null : supplier.getString("name"),
                supplier == null ? null : supplier.getString("vatNumber"),
                customer == null ? null : customer.getString("name"),
                d.getString("currency"),
                decimal(d.get("totalNet")),
                decimal(d.get("totalVat")),
                decimal(d.get("totalGross")),
                d.getString("source"),
                confidence == null ? 0.0 : confidence.doubleValue());
    }

    private static BigDecimal decimal(Object value) {
        return switch (value) {
            case Decimal128 d -> d.bigDecimalValue();
            case Number n -> new BigDecimal(n.toString());
            case null, default -> null;
        };
    }

    private static Date date(LocalDate value) {
        return Date.from(value.atStartOfDay(ZoneOffset.UTC).toInstant());
    }
}

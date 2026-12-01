package com.auditflow.api.adapter.out.mongo;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.auditflow.api.application.port.out.EvalRunStore;
import com.auditflow.api.domain.eval.EvalRun;
import com.auditflow.api.domain.eval.EvalScores;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

/**
 * {@code eval_runs}: one document per run (record mapped by Spring Data). The latest scores are
 * also exposed as gauges {@code auditflow.eval.score{metric=...}} for the Grafana dashboard.
 */
@Component
class MongoEvalRunStore implements EvalRunStore {

    static final String COLLECTION = "eval_runs";

    private static final Map<String, Function<EvalScores, Number>> METRICS = Map.of(
            "routing_accuracy", EvalScores::routingAccuracy,
            "fact_recall", EvalScores::factRecall,
            "citation_rate", EvalScores::citationRate,
            "relevancy_rate", EvalScores::relevancyRate,
            "groundedness_rate", EvalScores::groundednessRate);

    private final MongoTemplate mongo;
    private final Map<String, Double> latest = new ConcurrentHashMap<>();

    MongoEvalRunStore(MongoTemplate mongo, MeterRegistry registry) {
        this.mongo = mongo;
        METRICS.keySet()
                .forEach(metric -> Gauge.builder(
                                "auditflow.eval.score", latest, m -> m.getOrDefault(metric, Double.NaN))
                        .description("Latest golden-set evaluation score (0..1)")
                        .tag("metric", metric)
                        .register(registry));
    }

    @Override
    public void save(EvalRun run) {
        mongo.save(run, COLLECTION);
        METRICS.forEach((metric, getter) -> {
            Number value = getter.apply(run.scores());
            if (value != null) {
                latest.put(metric, value.doubleValue());
            }
        });
    }

    @Override
    public Optional<EvalRun> latest(String tenantId) {
        return Optional.ofNullable(mongo.findOne(
                query(where("tenantId").is(tenantId))
                        .with(Sort.by(Sort.Direction.DESC, "startedAt"))
                        .limit(1),
                EvalRun.class,
                COLLECTION));
    }

    double gauge(String metric) {
        return latest.getOrDefault(metric, Double.NaN);
    }
}

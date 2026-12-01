package com.auditflow.api.domain.eval;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Aggregated scores of a run. Rates are 0..1 over the cases where the metric applies; {@code null}
 * when no case had it (e.g. judge disabled).
 */
public record EvalScores(
        double routingAccuracy,
        Double factRecall,
        Double citationRate,
        Double relevancyRate,
        Double groundednessRate,
        long p50LatencyMs,
        long p95LatencyMs) {

    public static EvalScores of(List<EvalCaseResult> results) {
        double routing = results.isEmpty()
                ? 0
                : results.stream().filter(EvalCaseResult::routedCorrectly).count() / (double) results.size();
        List<Long> latencies = results.stream()
                .filter(r -> r.factRecall() != null)
                .map(EvalCaseResult::latencyMs)
                .sorted()
                .toList();
        return new EvalScores(
                routing,
                average(results, EvalCaseResult::factRecall),
                rate(results, EvalCaseResult::cited),
                rate(results, EvalCaseResult::relevant),
                rate(results, EvalCaseResult::grounded),
                percentile(latencies, 0.50),
                percentile(latencies, 0.95));
    }

    private static Double average(List<EvalCaseResult> results, Function<EvalCaseResult, Double> metric) {
        List<Double> values =
                results.stream().map(metric).filter(Objects::nonNull).toList();
        return values.isEmpty()
                ? null
                : values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    private static Double rate(List<EvalCaseResult> results, Function<EvalCaseResult, Boolean> metric) {
        List<Boolean> values =
                results.stream().map(metric).filter(Objects::nonNull).toList();
        return values.isEmpty()
                ? null
                : values.stream().filter(Boolean::booleanValue).count() / (double) values.size();
    }

    /** Nearest-rank percentile. */
    static long percentile(List<Long> sorted, double p) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int rank = (int) Math.ceil(p * sorted.size());
        return sorted.get(Math.max(0, rank - 1));
    }
}

package com.auditflow.api.adapter.out.eval;

import com.auditflow.api.application.port.out.GoldenSet;
import com.auditflow.api.domain.eval.EvalCase;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Golden set from a JSON file ({@code auditflow.evals.golden-set}, default on the classpath). */
@Component
class ClasspathGoldenSet implements GoldenSet {

    private final List<EvalCase> cases;

    ClasspathGoldenSet(
            JsonMapper json, @Value("${auditflow.evals.golden-set:classpath:evals/golden-set.json}") Resource file) {
        try (InputStream in = file.getInputStream()) {
            this.cases = List.copyOf(json.readValue(in, new TypeReference<List<EvalCase>>() {}));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read golden set " + file, e);
        }
    }

    @Override
    public List<EvalCase> cases() {
        return cases;
    }
}

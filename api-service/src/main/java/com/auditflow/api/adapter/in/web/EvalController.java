package com.auditflow.api.adapter.in.web;

import com.auditflow.api.adapter.in.web.tenant.CurrentTenant;
import com.auditflow.api.application.port.in.EvaluateUseCase;
import com.auditflow.api.domain.eval.EvalRun;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Golden-set evaluation of the configured models (P6). */
@RestController
@RequestMapping("/api/v1/evals")
@Tag(name = "Evals")
class EvalController {

    private final EvaluateUseCase evals;

    EvalController(EvaluateUseCase evals) {
        this.evals = evals;
    }

    @Operation(summary = "Run the golden set now (synchronous; minutes on a local model)")
    @PostMapping("/run")
    EvalRun run(@CurrentTenant String tenantId, @RequestParam(defaultValue = "true") boolean judge) {
        return evals.run(tenantId, judge);
    }

    @Operation(summary = "Latest evaluation run")
    @GetMapping("/latest")
    ResponseEntity<EvalRun> latest(@CurrentTenant String tenantId) {
        return ResponseEntity.of(evals.latest(tenantId));
    }
}

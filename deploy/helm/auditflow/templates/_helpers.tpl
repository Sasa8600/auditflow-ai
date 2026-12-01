{{- define "auditflow.name" -}}
{{- .Chart.Name | trunc 63 | trimSuffix "-" -}}
{{- end -}}

{{- define "auditflow.fullname" -}}
{{- if contains .Chart.Name .Release.Name -}}
{{- .Release.Name | trunc 63 | trimSuffix "-" -}}
{{- else -}}
{{- printf "%s-%s" .Release.Name .Chart.Name | trunc 63 | trimSuffix "-" -}}
{{- end -}}
{{- end -}}

{{- define "auditflow.labels" -}}
helm.sh/chart: {{ printf "%s-%s" .Chart.Name .Chart.Version }}
app.kubernetes.io/part-of: auditflow
app.kubernetes.io/instance: {{ .Release.Name }}
app.kubernetes.io/version: {{ .Values.image.tag | default .Chart.AppVersion | quote }}
app.kubernetes.io/managed-by: {{ .Release.Service }}
{{- end -}}

{{/* Selector labels for one component: include "auditflow.selector" (dict "ctx" . "component" "api-service") */}}
{{- define "auditflow.selector" -}}
app.kubernetes.io/name: {{ .component }}
app.kubernetes.io/instance: {{ .ctx.Release.Name }}
{{- end -}}

{{- define "auditflow.image" -}}
{{- printf "%s/auditflow-%s:%s" .ctx.Values.image.registry .component (.ctx.Values.image.tag | default .ctx.Chart.AppVersion) -}}
{{- end -}}

{{- define "auditflow.secretName" -}}
{{- .Values.secrets.existingSecret | default (printf "%s-secrets" (include "auditflow.fullname" .)) -}}
{{- end -}}

{{- define "auditflow.storageClaim" -}}
{{- .Values.storage.existingClaim | default (printf "%s-uploads" (include "auditflow.fullname" .)) -}}
{{- end -}}

{{/* Env shared by both Spring Boot services. */}}
{{- define "auditflow.springEnv" -}}
- name: SPRING_PROFILES_ACTIVE
  value: {{ .Values.config.springProfile | quote }}
- name: AUDITFLOW_STORAGE_ROOT
  value: {{ .Values.storage.mountPath | quote }}
- name: OTEL_SERVICE_NAME
  valueFrom:
    fieldRef:
      fieldPath: metadata.labels['app.kubernetes.io/name']
{{- if .Values.config.otlpEndpoint }}
- name: OTEL_EXPORTER_OTLP_ENDPOINT
  value: {{ .Values.config.otlpEndpoint | quote }}
{{- else }}
- name: MANAGEMENT_TRACING_EXPORT_OTLP_ENABLED
  value: "false"
- name: MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED
  value: "false"
{{- end }}
- name: MONGO_URI
  valueFrom: { secretKeyRef: { name: {{ include "auditflow.secretName" . }}, key: mongo-uri } }
- name: POSTGRES_USER
  valueFrom: { secretKeyRef: { name: {{ include "auditflow.secretName" . }}, key: postgres-user } }
- name: POSTGRES_PASSWORD
  valueFrom: { secretKeyRef: { name: {{ include "auditflow.secretName" . }}, key: postgres-password } }
- name: OPENAI_API_KEY
  valueFrom: { secretKeyRef: { name: {{ include "auditflow.secretName" . }}, key: openai-api-key, optional: true } }
{{- end -}}

{{- define "auditflow.probes" -}}
startupProbe:
  httpGet: { path: /actuator/health/liveness, port: http }
  periodSeconds: 5
  failureThreshold: 36
livenessProbe:
  httpGet: { path: /actuator/health/liveness, port: http }
  periodSeconds: 10
readinessProbe:
  httpGet: { path: /actuator/health/readiness, port: http }
  periodSeconds: 5
{{- end -}}

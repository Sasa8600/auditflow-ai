package com.auditflow.api.adapter.in.web.tenant;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Injects the caller's tenant id into a controller method parameter: the JWT tenant claim when the
 * request is authenticated, otherwise the {@code X-Tenant-Id} header or the configured default.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentTenant {}

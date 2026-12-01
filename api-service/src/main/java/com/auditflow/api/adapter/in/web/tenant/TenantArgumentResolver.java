package com.auditflow.api.adapter.in.web.tenant;

import com.auditflow.api.config.AuthProperties;
import com.auditflow.api.config.UploadProperties;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Resolves {@link CurrentTenant}. With a JWT the tenant comes <b>only</b> from the token (a header
 * cannot switch tenants); without one (security disabled) the header or the default is used.
 */
@Component
class TenantArgumentResolver implements HandlerMethodArgumentResolver, WebMvcConfigurer {

    static final String TENANT_HEADER = "X-Tenant-Id";
    private static final int MAX_LENGTH = 64;

    private final String defaultTenant;
    private final String tenantClaim;

    TenantArgumentResolver(UploadProperties upload, ObjectProvider<AuthProperties> auth) {
        this.defaultTenant = upload.defaultTenant();
        AuthProperties properties = auth.getIfAvailable();
        this.tenantClaim = properties == null ? "tenant_id" : properties.tenantClaim();
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(this);
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentTenant.class)
                && String.class.equals(parameter.getParameterType());
    }

    @Override
    public String resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mav,
            NativeWebRequest request,
            WebDataBinderFactory binderFactory) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwt) {
            String tenant = jwt.getToken().getClaimAsString(tenantClaim);
            if (tenant == null || tenant.isBlank()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Token has no " + tenantClaim + " claim");
            }
            return tenant;
        }
        String header = request.getHeader(TENANT_HEADER);
        if (header == null || header.isBlank()) {
            return defaultTenant;
        }
        if (header.length() > MAX_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, TENANT_HEADER + " is too long");
        }
        return header;
    }
}

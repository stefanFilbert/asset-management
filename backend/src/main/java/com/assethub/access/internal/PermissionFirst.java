package com.assethub.access.internal;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authorization.method.PreAuthorizeAuthorizationManager;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.util.SimpleMethodInvocation;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Evaluates a controller's {@code @PreAuthorize} before the request body is read and validated, so a caller without
 * the permission gets 403 whatever it sends (SRS §10 criterion 1), not 400 with the endpoint's validation rules.
 * Method security still checks again when the method runs. The rules use {@code @access} only, never the arguments.
 */
@Configuration(proxyBeanMethods = false)
class PermissionFirst implements WebMvcConfigurer, HandlerInterceptor {

	private final PreAuthorizeAuthorizationManager rules = new PreAuthorizeAuthorizationManager();

	PermissionFirst(ApplicationContext context) {
		var expressions = new DefaultMethodSecurityExpressionHandler();
		expressions.setApplicationContext(context);
		rules.setExpressionHandler(expressions);
		rules.setApplicationContext(context);
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/**");
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!(handler instanceof HandlerMethod method) || !hasRule(method)) {
			return true;
		}
		var resolved = method.createWithResolvedBean();
		var invocation = new SimpleMethodInvocation(resolved.getBean(), method.getMethod(),
				new Object[method.getMethodParameters().length]);
		var result = rules.authorize(SecurityContextHolder.getContextHolderStrategy().getContext()::getAuthentication, invocation);
		if (result != null && !result.isGranted()) {
			throw new AccessDeniedException("Access Denied");
		}
		return true;
	}

	private static boolean hasRule(HandlerMethod method) {
		return AnnotatedElementUtils.hasAnnotation(method.getMethod(), PreAuthorize.class)
				|| AnnotatedElementUtils.hasAnnotation(method.getBeanType(), PreAuthorize.class);
	}

}

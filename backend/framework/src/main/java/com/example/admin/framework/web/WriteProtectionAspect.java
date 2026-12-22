package com.example.admin.framework.web;

import com.example.admin.common.exception.BusinessException;
import com.example.admin.framework.cache.WriteWindow;
import com.example.admin.framework.security.context.LoginUserContext;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.regex.Pattern;

import static com.example.admin.common.error.CommonErrorCode.BAD_REQUEST;

@Aspect
@Component
@Order(10)
public class WriteProtectionAspect {
    public static final String HEADER = "Idempotency-Key";
    public static final String KEY_PATTERN = "^[a-zA-Z0-9_-]{1,64}$";
    private static final Pattern VALID_KEY = Pattern.compile(KEY_PATTERN);
    private static final Set<String> WRITES = Set.of("POST", "PUT", "PATCH", "DELETE");
    private final HttpServletRequest request;
    private final LoginUserContext context;
    private final WriteWindow window;

    public WriteProtectionAspect(HttpServletRequest request, LoginUserContext context, WriteWindow window) {
        this.request = request;
        this.context = context;
        this.window = window;
    }

    public static boolean protects(String method) {
        return WRITES.contains(method);
    }

    @Before("@within(org.springframework.web.bind.annotation.RestController) && "
            + "@annotation(cn.dev33.satoken.annotation.SaCheckPermission)")
    public void guard(JoinPoint call) {
        if (!protects(request.getMethod())) return;
        String key = request.getHeader(HEADER);
        if (key != null && !VALID_KEY.matcher(key).matches()) throw new BusinessException(BAD_REQUEST);
        var method = call.getSignature();
        window.reserve(context.current().id(), method.getDeclaringTypeName() + "." + method.getName(), key);
    }
}

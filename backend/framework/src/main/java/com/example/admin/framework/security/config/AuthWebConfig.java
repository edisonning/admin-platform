package com.example.admin.framework.security.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import com.example.admin.framework.security.context.LoginUserContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
public class AuthWebConfig implements WebMvcConfigurer {
    private final LoginUserContext context;

    public AuthWebConfig(LoginUserContext context) {
        this.context = context;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handler -> {
            if (handler instanceof HandlerMethod) context.current();
        })).addPathPatterns("/api/**");
    }
}

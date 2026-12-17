package com.hospital.management.config;

import com.hospital.management.interceptor.LoginInterceptor;
import com.hospital.management.interceptor.RoleInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * MVC 配置：注册登录拦截器、角色授权拦截器与 403 提示页。
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 1. 认证：未登录重定向登录页
        registry.addInterceptor(new LoginInterceptor())
                .addPathPatterns("/**")
                .excludePathPatterns(
                        "/login",
                        "/register",
                        "/css/**",
                        "/js/**",
                        "/images/**",
                        "/favicon.ico",
                        "/error",
                        "/error/**"
                )
                .order(1);

        // 2. 授权：已登录但角色不符返回 403，必须在认证之后执行
        registry.addInterceptor(new RoleInterceptor())
                .addPathPatterns("/**")
                .excludePathPatterns(RoleInterceptor.PUBLIC_PATHS.toArray(new String[0]))
                .order(2);
    }

    /**
     * 403 提示页。
     * 授权拦截器拒绝请求后以转发方式渲染该页面，转发会保留原始请求方法（POST 等），
     * 因此这里不能用只支持 GET 的视图控制器，否则用户越权提交表单会退化成 405。
     * 该类由组件扫描注册，不能再通过 @Bean 重复注册，否则会出现映射冲突。
     */
    @Controller
    static class ForbiddenPageController {

        @RequestMapping("/403")
        public String forbidden() {
            return "403";
        }
    }
}

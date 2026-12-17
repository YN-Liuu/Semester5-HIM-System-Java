package com.hospital.management.interceptor;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.util.SessionUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色授权拦截器：已登录但角色不具备访问权限时返回 403。
 * 采用默认拒绝策略，未显式登记规则的路径一律拒绝，
 * 避免新增业务模块忘记配置权限时被自动开放。
 */
public class RoleInterceptor implements HandlerInterceptor {

    /**
     * 公共路径：不参与认证与授权判断。
     * /logout 仅作废当前会话，不涉及他人数据，保持与登录时一致的行为。
     */
    public static final List<String> PUBLIC_PATHS = List.of(
            "/login",
            "/register",
            "/logout",
            "/403",
            "/css/**",
            "/js/**",
            "/images/**",
            "/favicon.ico",
            "/error",
            "/error/**"
    );

    /**
     * 所有已登录角色均可访问的路径。
     */
    public static final List<String> ALL_ROLES_ALLOWED = List.of("/");

    /**
     * 已配置角色规则的业务路径：路径模式 -> 允许的角色集合。
     * 新增业务模块时必须在此显式登记，否则该路径对所有角色返回 403。
     * 多条规则同时匹配时按“最具体优先”判定，不依赖 Map 的遍历顺序。
     */
    public static final Map<String, Set<String>> DEFAULT_ROLE_RULES = Map.ofEntries(
            // 写操作路径更具体，必须优先于下面的只读路径
            Map.entry("/operating-rooms/manage/**", Set.of("ADMIN")),
            Map.entry("/operating-rooms/**", Set.of("ADMIN", "DOCTOR", "NURSE")),
            Map.entry("/nurses/manage/**", Set.of("ADMIN")),
            Map.entry("/nurses/**", Set.of("ADMIN", "DOCTOR", "NURSE")),
            Map.entry("/doctors/manage/**", Set.of("ADMIN")),
            Map.entry("/doctors/**", Set.of("ADMIN", "DOCTOR", "NURSE")),
            Map.entry("/beds/manage/**", Set.of("ADMIN")),
            Map.entry("/beds/**", Set.of("ADMIN", "DOCTOR", "NURSE")),
            Map.entry("/patients/manage/**", Set.of("ADMIN")),
            Map.entry("/patients/**", Set.of("ADMIN", "DOCTOR", "NURSE")),
            Map.entry("/surgeries/manage/**", Set.of("ADMIN")),
            Map.entry("/surgeries/**", Set.of("ADMIN", "DOCTOR", "NURSE")),
            Map.entry("/assistances/manage/**", Set.of("ADMIN")),
            Map.entry("/assistances/**", Set.of("ADMIN", "DOCTOR", "NURSE")),
            Map.entry("/diagnoses/manage/**", Set.of("ADMIN")),
            Map.entry("/diagnoses/**", Set.of("ADMIN", "DOCTOR")),
            Map.entry("/receipts/**", Set.of("ADMIN")),
            Map.entry("/prescriptions/manage/**", Set.of("ADMIN")),
            Map.entry("/prescriptions/**", Set.of("ADMIN", "DOCTOR")),
            // 账号审核：仅管理员可见可操作
            Map.entry("/users/**", Set.of("ADMIN"))
    );

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private final List<String> publicPaths;

    private final List<String> openPaths;

    private final Map<String, Set<String>> roleRules;

    public RoleInterceptor() {
        this(PUBLIC_PATHS, ALL_ROLES_ALLOWED, DEFAULT_ROLE_RULES);
    }

    /**
     * 供测试注入自定义规则使用。
     */
    public RoleInterceptor(List<String> publicPaths, List<String> openPaths,
                           Map<String, Set<String>> roleRules) {
        this.publicPaths = List.copyOf(publicPaths);
        this.openPaths = List.copyOf(openPaths);
        this.roleRules = new LinkedHashMap<>(roleRules);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        String path = resolvePath(request);

        if (matches(publicPaths, path)) {
            return true;
        }

        LoginUser loginUser = SessionUtils.getLoginUser(request);
        if (loginUser == null) {
            // 正常流程由 LoginInterceptor 先行处理，此处为兜底，避免未登录被误判为 403
            response.sendRedirect(request.getContextPath() + "/login");
            return false;
        }

        if (matches(openPaths, path)) {
            return true;
        }

        // 多条规则可能同时匹配（如 /operating-rooms/** 与 /operating-rooms/manage/**），
        // 取最具体的一条判定，避免宽泛规则放行导致权限扩大
        String matchedPattern = null;
        Set<String> matchedRoles = null;
        for (Map.Entry<String, Set<String>> rule : roleRules.entrySet()) {
            if (MATCHER.match(rule.getKey(), path)
                    && (matchedPattern == null || specificity(rule.getKey()) > specificity(matchedPattern))) {
                matchedPattern = rule.getKey();
                matchedRoles = rule.getValue();
            }
        }

        if (matchedRoles != null && matchedRoles.contains(loginUser.getRole())) {
            return true;
        }

        // 未登记规则的受保护路径，或角色不在允许集合内：默认拒绝
        return deny(request, response);
    }

    /**
     * 规则具体度：模式中非通配字符越多越具体。
     */
    private int specificity(String pattern) {
        return pattern.replace("*", "").length();
    }

    private String resolvePath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            uri = uri.substring(contextPath.length());
        }
        return uri.isEmpty() ? "/" : uri;
    }

    private boolean matches(List<String> patterns, String path) {
        for (String pattern : patterns) {
            if (MATCHER.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    private boolean deny(HttpServletRequest request, HttpServletResponse response) throws Exception {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        request.getRequestDispatcher("/403").forward(request, response);
        return false;
    }
}

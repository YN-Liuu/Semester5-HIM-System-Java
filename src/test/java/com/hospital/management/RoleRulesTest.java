package com.hospital.management;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.interceptor.RoleInterceptor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RoleInterceptor 规则匹配单元测试。
 * 使用测试专用路径与规则验证放行/拒绝分支，不创建正式业务 Controller。
 */
class RoleRulesTest {

    /** 仅测试使用的探针控制器 */
    @RestController
    static class ProbeController {

        @GetMapping("/system/probe")
        String system() {
            return "ok";
        }

        @GetMapping("/unregistered/probe")
        String unregistered() {
            return "ok";
        }
    }

    private MockMvc mockMvcWithRules() {
        Map<String, Set<String>> rules = new LinkedHashMap<>();
        rules.put("/system/**", Set.of("ADMIN"));

        return MockMvcBuilders.standaloneSetup(new ProbeController())
                .addInterceptors(new RoleInterceptor(
                        RoleInterceptor.PUBLIC_PATHS,
                        RoleInterceptor.ALL_ROLES_ALLOWED,
                        rules))
                .build();
    }

    @Test
    @DisplayName("规则内角色放行")
    void allowedRolePasses() throws Exception {
        mockMvcWithRules().perform(get("/system/probe").session(sessionOf("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("角色不匹配返回 403 并转发 403 页面")
    void mismatchedRoleIsForbidden() throws Exception {
        mockMvcWithRules().perform(get("/system/probe").session(sessionOf("DOCTOR")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("未登记规则的业务路径默认拒绝")
    void unregisteredPathIsForbidden() throws Exception {
        mockMvcWithRules().perform(get("/unregistered/probe").session(sessionOf("ADMIN")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("公共路径不参与授权判断")
    void publicPathIsNotChecked() throws Exception {
        // 无对应处理器的公共路径应返回 404，而不是 403
        mockMvcWithRules().perform(get("/css/not-exists.css").session(sessionOf("PATIENT")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("未登录时兜底跳转登录页而非 403")
    void anonymousIsRedirected() throws Exception {
        mockMvcWithRules().perform(get("/system/probe"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    private MockHttpSession sessionOf(String role) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(1L, "probe", role, "X001"));
        return session;
    }
}

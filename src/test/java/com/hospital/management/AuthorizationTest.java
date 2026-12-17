package com.hospital.management;

import com.hospital.management.dto.LoginUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 授权基础设施集成测试：认证优先、角色放行、默认拒绝、403 页面。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthorizationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("未登录访问受保护页面仍跳转 /login，而不是 403")
    void anonymousRedirectsToLoginBeforeAuthorization() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("四种角色均可访问首页")
    void allRolesCanAccessHome() throws Exception {
        String[][] users = {
                {"1", "admin", "ADMIN", null},
                {"2", "doctor001", "DOCTOR", "D001"},
                {"3", "nurse001", "NURSE", "N001"},
                {"4", "patient001", "PATIENT", "ZY20261201001"}
        };
        for (String[] user : users) {
            mockMvc.perform(get("/").session(sessionOf(user)))
                    .andExpect(status().isOk())
                    .andExpect(view().name("index"));
        }
    }

    @Test
    @DisplayName("未登记规则的受保护路径默认拒绝，返回 403 且转发 403 页面")
    void unregisteredPathIsDenied() throws Exception {
        // 当前没有任何业务模块，任何未登记的路径都必须拒绝，防止新增模块忘记配置权限
        mockMvc.perform(get("/system/users").session(sessionOf("1", "admin", "ADMIN", null)))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("403 页面可以正常渲染")
    void forbiddenPageRenders() throws Exception {
        mockMvc.perform(get("/403").session(sessionOf("1", "admin", "ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("403"));
    }

    @Test
    @DisplayName("静态资源仍可匿名访问")
    void staticResourceRemainsPublic() throws Exception {
        mockMvc.perform(get("/css/app.css"))
                .andExpect(status().isOk());
    }

    private MockHttpSession sessionOf(String[] user) {
        return sessionOf(user[0], user[1], user[2], user[3]);
    }

    private MockHttpSession sessionOf(String id, String username, String role, String businessId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY,
                new LoginUser(Long.valueOf(id), username, role, businessId));
        return session;
    }
}

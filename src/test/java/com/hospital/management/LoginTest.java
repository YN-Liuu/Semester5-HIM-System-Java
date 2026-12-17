package com.hospital.management;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.SysUser;
import com.hospital.management.service.SysUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.Enumeration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 登录、Session 与登录拦截验证。
 * 使用隔离数据库，测试方法均在事务中执行并自动回滚。
 */
@SpringBootTest
@AutoConfigureMockMvc
class LoginTest {

    /** 初始化数据中的管理员账号与测试密码（见 sql/README.md） */
    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_PASSWORD = "Admin@123";

    /** 管理员密码的真实 BCrypt 哈希，用于构造停用账号测试数据 */
    private static final String ADMIN_BCRYPT_HASH =
            "$2y$10$7Pc..RVSR4D5/21Fmyicge.e/t7uDELubWN9MP/TBFIb9/HJUB2mq";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SysUserService sysUserService;

    @Test
    @DisplayName("正确账号密码登录成功，Session 保存 LoginUser 且不含密码")
    void loginSuccessStoresLoginUser() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String sessionIdBefore = session.getId();

        MvcResult result = mockMvc.perform(post("/login")
                        .session(session)
                        .param("username", ADMIN_USERNAME)
                        .param("password", ADMIN_PASSWORD))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andReturn();

        LoginUser loginUser = (LoginUser) session.getAttribute(LoginUser.SESSION_KEY);
        assertNotNull(loginUser, "登录成功后 Session 中必须存在 LOGIN_USER");
        assertEquals(ADMIN_USERNAME, loginUser.getUsername());
        assertEquals("ADMIN", loginUser.getRole());
        assertNull(loginUser.getBusinessId(), "管理员 businessId 必须为 null");
        assertNotNull(loginUser.getUserId());

        // Session 中不得出现密码或密码哈希
        Enumeration<String> names = session.getAttributeNames();
        while (names.hasMoreElements()) {
            Object value = session.getAttribute(names.nextElement());
            assertFalse(String.valueOf(value).contains("$2"),
                    "Session 中不允许出现 BCrypt 哈希");
        }

        // 登录后 Session ID 必须更换
        assertNotEquals(sessionIdBefore, result.getRequest().getSession().getId(),
                "登录成功后 Session ID 应已更换");
    }

    @Test
    @DisplayName("密码错误登录失败并重定向 /login?error")
    void wrongPasswordFails() throws Exception {
        mockMvc.perform(post("/login")
                        .param("username", ADMIN_USERNAME)
                        .param("password", "WrongPassword@1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    @DisplayName("用户名不存在登录失败并重定向 /login?error")
    void unknownUserFails() throws Exception {
        mockMvc.perform(post("/login")
                        .param("username", "no_such_user")
                        .param("password", "AnyPassword@1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    @Transactional
    @DisplayName("停用账号密码正确也不能登录，重定向 /login?disabled")
    void disabledAccountCannotLogin() throws Exception {
        SysUser disabled = new SysUser();
        disabled.setUsername("test_disabled_user");
        disabled.setPassword(ADMIN_BCRYPT_HASH);
        disabled.setRole("ADMIN");
        disabled.setStatus(0);
        assertTrue(sysUserService.save(disabled), "停用测试账号应创建成功");

        mockMvc.perform(post("/login")
                        .param("username", "test_disabled_user")
                        .param("password", ADMIN_PASSWORD))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?disabled"));
    }

    @Test
    @DisplayName("未登录访问 / 跳转 /login")
    void anonymousAccessRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("登录后访问 / 正常返回首页视图")
    void authenticatedAccessReturnsIndex() throws Exception {
        MockHttpSession session = loginAndGetSession();

        mockMvc.perform(get("/").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("index"));
    }

    @Test
    @DisplayName("静态资源不受登录拦截影响")
    void staticResourceIsNotIntercepted() throws Exception {
        mockMvc.perform(get("/css/app.css"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("退出登录后 Session 失效且再访问 / 跳转登录页")
    void logoutInvalidatesSession() throws Exception {
        MockHttpSession session = loginAndGetSession();

        mockMvc.perform(post("/logout").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));

        assertTrue(session.isInvalid(), "退出登录后 Session 必须失效");

        mockMvc.perform(get("/").session(new MockHttpSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    private MockHttpSession loginAndGetSession() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/login")
                        .session(session)
                        .param("username", ADMIN_USERNAME)
                        .param("password", ADMIN_PASSWORD))
                .andExpect(redirectedUrl("/"));
        return session;
    }
}

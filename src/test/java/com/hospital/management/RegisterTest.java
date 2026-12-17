package com.hospital.management;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Doctor;
import com.hospital.management.entity.SysUser;
import com.hospital.management.service.DoctorService;
import com.hospital.management.service.SysUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 自助注册验证：可注册角色、业务编号绑定、重复校验与注册后登录。
 * 每个测试方法在事务中执行并自动回滚，不污染初始化数据。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RegisterTest {

    private static final String DOCTOR_NO = "TDOCREG0001";

    private static final String USERNAME = "reg_test_doctor";

    private static final String PASSWORD = "Regtest123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private DoctorService doctorService;

    @Test
    @DisplayName("未登录可访问注册页，返回 register 视图")
    void registerPageAccessible() throws Exception {
        mockMvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(view().name("register"));
    }

    @Test
    @DisplayName("医生账号注册成功：密码加密落库、绑定工号、状态为待审核且不能登录")
    void registerDoctorSuccessfully() throws Exception {
        createDoctor(DOCTOR_NO);

        mockMvc.perform(post("/register")
                        .param("username", USERNAME)
                        .param("password", PASSWORD)
                        .param("confirmPassword", PASSWORD)
                        .param("role", "DOCTOR")
                        .param("businessId", DOCTOR_NO))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?registered"));

        SysUser saved = sysUserService.lambdaQuery()
                .eq(SysUser::getUsername, USERNAME)
                .one();
        assertNotNull(saved, "注册成功后应写入 sys_user");
        assertEquals("DOCTOR", saved.getRole());
        assertEquals(DOCTOR_NO, saved.getDoctorNo());
        assertEquals(Integer.valueOf(0), saved.getStatus(), "自助注册账号必须为待审核状态 status=0");
        assertNotNull(saved.getPassword());
        assertNotEquals(PASSWORD, saved.getPassword(), "数据库不得保存明文密码");
        assertTrue(saved.getPassword().startsWith("$2"), "密码应为 BCrypt 哈希");

        // 待审核账号即使密码正确也不允许登录，且不建立会话
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/login")
                        .session(session)
                        .param("username", USERNAME)
                        .param("password", PASSWORD))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?disabled"));
        assertNull(session.getAttribute(LoginUser.SESSION_KEY), "待审核账号不得建立登录会话");
    }

    @Test
    @DisplayName("用户名重复注册被拒绝并回显原因")
    void duplicateUsernameRejected() throws Exception {
        createDoctor(DOCTOR_NO);

        mockMvc.perform(post("/register")
                        .param("username", "admin")
                        .param("password", PASSWORD)
                        .param("confirmPassword", PASSWORD)
                        .param("role", "DOCTOR")
                        .param("businessId", DOCTOR_NO))
                .andExpect(status().isOk())
                .andExpect(view().name("register"))
                .andExpect(model().attribute("error", "用户名已被占用，请更换"));
    }

    @Test
    @DisplayName("两次密码不一致被拒绝")
    void passwordMismatchRejected() throws Exception {
        createDoctor(DOCTOR_NO);

        mockMvc.perform(post("/register")
                        .param("username", USERNAME)
                        .param("password", PASSWORD)
                        .param("confirmPassword", "Other123")
                        .param("role", "DOCTOR")
                        .param("businessId", DOCTOR_NO))
                .andExpect(view().name("register"))
                .andExpect(model().attribute("error", "两次输入的密码不一致"));
    }

    @Test
    @DisplayName("弱密码（缺少数字）被拒绝")
    void weakPasswordRejected() throws Exception {
        createDoctor(DOCTOR_NO);

        mockMvc.perform(post("/register")
                        .param("username", USERNAME)
                        .param("password", "abcdef")
                        .param("confirmPassword", "abcdef")
                        .param("role", "DOCTOR")
                        .param("businessId", DOCTOR_NO))
                .andExpect(view().name("register"))
                .andExpect(model().attribute("error", "密码需为 6-32 位，且同时包含字母和数字"));
    }

    @Test
    @DisplayName("注册管理员被拒绝")
    void adminRoleRejected() throws Exception {
        mockMvc.perform(post("/register")
                        .param("username", USERNAME)
                        .param("password", PASSWORD)
                        .param("confirmPassword", PASSWORD)
                        .param("role", "ADMIN")
                        .param("businessId", ""))
                .andExpect(view().name("register"))
                .andExpect(model().attribute("error", "管理员账号不开放注册，请联系系统管理员"));
    }

    @Test
    @DisplayName("业务编号不存在时注册被拒绝")
    void unknownBusinessIdRejected() throws Exception {
        mockMvc.perform(post("/register")
                        .param("username", USERNAME)
                        .param("password", PASSWORD)
                        .param("confirmPassword", PASSWORD)
                        .param("role", "DOCTOR")
                        .param("businessId", "NOT_EXIST_NO"))
                .andExpect(view().name("register"))
                .andExpect(model().attribute("error", "医生工号不存在，请核对后重试"));
    }

    @Test
    @DisplayName("同一工号不能重复绑定账号")
    void businessIdAlreadyBoundRejected() throws Exception {
        createDoctor(DOCTOR_NO);

        mockMvc.perform(post("/register")
                        .param("username", USERNAME)
                        .param("password", PASSWORD)
                        .param("confirmPassword", PASSWORD)
                        .param("role", "DOCTOR")
                        .param("businessId", DOCTOR_NO))
                .andExpect(redirectedUrl("/login?registered"));

        mockMvc.perform(post("/register")
                        .param("username", "reg_test_doctor_2")
                        .param("password", PASSWORD)
                        .param("confirmPassword", PASSWORD)
                        .param("role", "DOCTOR")
                        .param("businessId", DOCTOR_NO))
                .andExpect(view().name("register"))
                .andExpect(model().attribute("error", "该医生工号已注册过账号，请直接登录"));

        assertFalse(sysUserService.lambdaQuery()
                        .eq(SysUser::getDoctorNo, DOCTOR_NO).count() > 1,
                "同一工号只允许绑定一个账号");
    }

    @Test
    @DisplayName("已登录用户访问注册页跳转首页")
    void loggedInUserRedirected() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/login")
                        .session(session)
                        .param("username", "admin")
                        .param("password", "Admin@123"))
                .andExpect(redirectedUrl("/"));

        mockMvc.perform(get("/register").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
    }

    @Test
    @DisplayName("已登录用户提交注册请求被拦截，不会创建新账号")
    void loggedInUserCannotRegister() throws Exception {
        createDoctor(DOCTOR_NO);
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/login")
                        .session(session)
                        .param("username", "admin")
                        .param("password", "Admin@123"))
                .andExpect(redirectedUrl("/"));

        mockMvc.perform(post("/register")
                        .session(session)
                        .param("username", USERNAME)
                        .param("password", PASSWORD)
                        .param("confirmPassword", PASSWORD)
                        .param("role", "DOCTOR")
                        .param("businessId", DOCTOR_NO))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));

        assertEquals(0, sysUserService.lambdaQuery()
                        .eq(SysUser::getUsername, USERNAME).count(),
                "已登录用户不得通过注册接口创建账号");
    }

    private void createDoctor(String doctorNo) {
        Doctor doctor = new Doctor();
        doctor.setDoctorNo(doctorNo);
        doctor.setName("注册测试医生");
        doctor.setTitle("住院医师");
        assertTrue(doctorService.save(doctor), "测试医生应创建成功");
    }
}

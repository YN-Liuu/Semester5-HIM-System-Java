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

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 自助注册管理员审核机制集成测试。
 * 覆盖权限控制、待审核列表、审核通过、拒绝删除、完整注册审核流程。
 * 每个测试方法在事务中执行并自动回滚，不污染初始化数据。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SysUserReviewTest {

    /** 初始化脚本中 admin 的 BCrypt 哈希，仅用于构造不校验密码的场景 */
    private static final String BCRYPT_HASH =
            "$2y$10$7Pc..RVSR4D5/21Fmyicge.e/t7uDELubWN9MP/TBFIb9/HJUB2mq";

    private static final String DOCTOR_NO = "TREVDOC01";

    private static final String PASSWORD = "Review123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private DoctorService doctorService;

    // ---------- 权限 ----------

    @Test
    @DisplayName("管理员可以访问待审核账号列表")
    void adminCanAccessPendingList() throws Exception {
        mockMvc.perform(get("/users/pending").session(adminSession()))
                .andExpect(status().isOk())
                .andExpect(view().name("user/pending"))
                .andExpect(model().attributeExists("accounts"))
                .andExpect(model().attribute("activeMenu", "users"));
    }

    @Test
    @DisplayName("医生访问待审核列表返回 403")
    void doctorCannotAccessPendingList() throws Exception {
        mockMvc.perform(get("/users/pending").session(sessionOf(2L, "doctor001", "DOCTOR", "D001")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("护士访问待审核列表返回 403")
    void nurseCannotAccessPendingList() throws Exception {
        mockMvc.perform(get("/users/pending").session(sessionOf(3L, "nurse001", "NURSE", "N001")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("病人访问待审核列表返回 403")
    void patientCannotAccessPendingList() throws Exception {
        mockMvc.perform(get("/users/pending")
                        .session(sessionOf(4L, "patient001", "PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("未登录访问待审核列表跳转登录页")
    void anonymousRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/users/pending"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("非管理员不能调用审核通过接口")
    void nonAdminCannotApprove() throws Exception {
        createDoctor(DOCTOR_NO);
        SysUser pending = savePendingUser("review_doctor_user", "DOCTOR", DOCTOR_NO);

        mockMvc.perform(post("/users/" + pending.getId() + "/approve")
                        .session(sessionOf(2L, "doctor001", "DOCTOR", "D001")))
                .andExpect(status().isForbidden());

        assertEquals(Integer.valueOf(0), sysUserService.getById(pending.getId()).getStatus(),
                "越权调用不得改变账号状态");
    }

    // ---------- 待审核列表 ----------

    @Test
    @DisplayName("待审核账号出现在列表，页面不输出密码哈希")
    void pendingAccountAppearsWithoutPassword() throws Exception {
        createDoctor(DOCTOR_NO);
        savePendingUser("review_doctor_user", "DOCTOR", DOCTOR_NO);

        mockMvc.perform(get("/users/pending").session(adminSession()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("review_doctor_user")))
                .andExpect(content().string(containsString("TREVDOC01")))
                .andExpect(content().string(not(containsString("$2y$"))))
                .andExpect(content().string(not(containsString("$2a$"))));
    }

    @Test
    @DisplayName("管理员账号不出现在待审核列表，也不能被审核或拒绝")
    void adminAccountIsNotReviewable() throws Exception {
        SysUser admin = new SysUser();
        admin.setUsername("review_admin_pending");
        admin.setPassword(BCRYPT_HASH);
        admin.setRole("ADMIN");
        admin.setStatus(0);
        assertTrue(sysUserService.save(admin), "前置条件：待审核状态的 ADMIN 账号应写入成功");

        List<SysUser> pending = sysUserService.listPending();
        assertTrue(pending.stream().noneMatch(item -> "ADMIN".equals(item.getRole())),
                "待审核列表不得包含管理员账号");

        mockMvc.perform(get("/users/pending").session(adminSession()))
                .andExpect(content().string(not(containsString("review_admin_pending"))));

        mockMvc.perform(post("/users/" + admin.getId() + "/approve").session(adminSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/users/pending"))
                .andExpect(flash().attribute("error", containsString("审核失败")));
        assertEquals(Integer.valueOf(0), sysUserService.getById(admin.getId()).getStatus(),
                "管理员账号不得被审核通过");

        mockMvc.perform(post("/users/" + admin.getId() + "/reject").session(adminSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/users/pending"))
                .andExpect(flash().attribute("error", containsString("拒绝失败")));
        assertNotNull(sysUserService.getById(admin.getId()), "管理员账号不得被拒绝删除");
    }

    // ---------- 审核通过 ----------

    @Test
    @DisplayName("审核通过后账号状态变为启用")
    void approveSetsStatusEnabled() throws Exception {
        createDoctor(DOCTOR_NO);
        SysUser pending = savePendingUser("review_doctor_user", "DOCTOR", DOCTOR_NO);

        mockMvc.perform(post("/users/" + pending.getId() + "/approve").session(adminSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/users/pending"))
                .andExpect(flash().attribute("success", containsString("审核通过")));

        SysUser approved = sysUserService.getById(pending.getId());
        assertNotNull(approved, "审核通过只改状态，不得删除记录");
        assertEquals(Integer.valueOf(1), approved.getStatus(), "审核通过后 status 必须为 1");
        assertEquals("DOCTOR", approved.getRole(), "审核不得修改角色");
        assertEquals(DOCTOR_NO, approved.getDoctorNo(), "审核不得修改业务编号");
    }

    @Test
    @DisplayName("审核通过后账号可以正常登录并建立会话")
    void approvedAccountCanLogin() throws Exception {
        createDoctor(DOCTOR_NO);
        SysUser pending = registerDoctor("review_flow_user", DOCTOR_NO);

        mockMvc.perform(post("/users/" + pending.getId() + "/approve").session(adminSession()))
                .andExpect(redirectedUrl("/users/pending"));

        MockHttpSession loginSession = new MockHttpSession();
        mockMvc.perform(post("/login")
                        .session(loginSession)
                        .param("username", "review_flow_user")
                        .param("password", PASSWORD))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));

        Object loginUser = loginSession.getAttribute(LoginUser.SESSION_KEY);
        assertNotNull(loginUser, "审核通过后登录应建立会话");
        assertEquals("DOCTOR", ((LoginUser) loginUser).getRole());
        assertEquals(DOCTOR_NO, ((LoginUser) loginUser).getBusinessId());
    }

    @Test
    @DisplayName("已审核通过的账号不能被拒绝删除")
    void approvedAccountCannotBeRejected() throws Exception {
        createDoctor(DOCTOR_NO);
        SysUser pending = savePendingUser("review_doctor_user", "DOCTOR", DOCTOR_NO);

        mockMvc.perform(post("/users/" + pending.getId() + "/approve").session(adminSession()))
                .andExpect(redirectedUrl("/users/pending"));

        mockMvc.perform(post("/users/" + pending.getId() + "/reject").session(adminSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/users/pending"))
                .andExpect(flash().attribute("error", containsString("拒绝失败")));

        SysUser stillThere = sysUserService.getById(pending.getId());
        assertNotNull(stillThere, "已启用账号不得被拒绝删除");
        assertEquals(Integer.valueOf(1), stillThere.getStatus());
    }

    // ---------- 拒绝申请 ----------

    @Test
    @DisplayName("拒绝申请后账号记录被物理删除")
    void rejectDeletesAccount() throws Exception {
        createDoctor(DOCTOR_NO);
        SysUser pending = savePendingUser("review_doctor_user", "DOCTOR", DOCTOR_NO);

        mockMvc.perform(post("/users/" + pending.getId() + "/reject").session(adminSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/users/pending"))
                .andExpect(flash().attribute("success", containsString("拒绝")));

        assertNull(sysUserService.getById(pending.getId()), "拒绝后账号记录必须被删除");
    }

    @Test
    @DisplayName("拒绝申请后用户名与业务编号可以重新注册")
    void rejectedIdentityCanRegisterAgain() throws Exception {
        createDoctor(DOCTOR_NO);
        SysUser pending = savePendingUser("review_doctor_user", "DOCTOR", DOCTOR_NO);

        mockMvc.perform(post("/users/" + pending.getId() + "/reject").session(adminSession()))
                .andExpect(redirectedUrl("/users/pending"));

        mockMvc.perform(post("/register")
                        .param("username", "review_doctor_user")
                        .param("password", PASSWORD)
                        .param("confirmPassword", PASSWORD)
                        .param("role", "DOCTOR")
                        .param("businessId", DOCTOR_NO))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?registered"));

        SysUser reRegistered = sysUserService.lambdaQuery()
                .eq(SysUser::getUsername, "review_doctor_user")
                .one();
        assertNotNull(reRegistered, "拒绝后用户名与工号应可重新注册");
        assertEquals(Integer.valueOf(0), reRegistered.getStatus(), "重新注册后仍应为待审核状态");
    }

    @Test
    @DisplayName("已删除账号不能重复审核")
    void deletedAccountCannotBeReviewedAgain() throws Exception {
        createDoctor(DOCTOR_NO);
        SysUser pending = savePendingUser("review_doctor_user", "DOCTOR", DOCTOR_NO);

        mockMvc.perform(post("/users/" + pending.getId() + "/reject").session(adminSession()))
                .andExpect(redirectedUrl("/users/pending"));

        mockMvc.perform(post("/users/" + pending.getId() + "/approve").session(adminSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/users/pending"))
                .andExpect(flash().attribute("error", containsString("审核失败")));

        mockMvc.perform(post("/users/" + pending.getId() + "/reject").session(adminSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/users/pending"))
                .andExpect(flash().attribute("error", containsString("拒绝失败")));

        assertNull(sysUserService.getById(pending.getId()));
    }

    // ---------- 完整流程 ----------

    @Test
    @DisplayName("注册→待审核→管理员通过→登录成功的完整流程")
    void fullRegisterReviewLoginFlow() throws Exception {
        createDoctor(DOCTOR_NO);

        mockMvc.perform(post("/register")
                        .param("username", "review_flow_user")
                        .param("password", PASSWORD)
                        .param("confirmPassword", PASSWORD)
                        .param("role", "DOCTOR")
                        .param("businessId", DOCTOR_NO))
                .andExpect(redirectedUrl("/login?registered"));

        // 待审核阶段不能登录
        mockMvc.perform(post("/login")
                        .param("username", "review_flow_user")
                        .param("password", PASSWORD))
                .andExpect(redirectedUrl("/login?disabled"));

        SysUser pending = sysUserService.lambdaQuery()
                .eq(SysUser::getUsername, "review_flow_user")
                .one();
        assertNotNull(pending);
        assertEquals(Integer.valueOf(0), pending.getStatus());

        // 管理员在列表中看到该账号并通过审核
        mockMvc.perform(get("/users/pending").session(adminSession()))
                .andExpect(content().string(containsString("review_flow_user")));

        mockMvc.perform(post("/users/" + pending.getId() + "/approve").session(adminSession()))
                .andExpect(redirectedUrl("/users/pending"));

        MockHttpSession loginSession = new MockHttpSession();
        mockMvc.perform(post("/login")
                        .session(loginSession)
                        .param("username", "review_flow_user")
                        .param("password", PASSWORD))
                .andExpect(redirectedUrl("/"));
        assertNotNull(loginSession.getAttribute(LoginUser.SESSION_KEY), "审核通过后应能登录");

        // 审核后不再出现在待审核列表
        assertFalse(sysUserService.listPending().stream()
                        .anyMatch(item -> pending.getId().equals(item.getId())),
                "已审核账号不应继续留在待审核列表");
    }

    // ---------- 辅助方法 ----------

    private MockHttpSession adminSession() {
        return sessionOf(1L, "admin", "ADMIN", null);
    }

    private MockHttpSession sessionOf(Long id, String username, String role, String businessId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(id, username, role, businessId));
        return session;
    }

    /** 直接构造待审核账号，用于不关心密码的审核场景 */
    private SysUser savePendingUser(String username, String role, String businessId) {
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPassword(BCRYPT_HASH);
        user.setRole(role);
        user.setStatus(0);
        switch (role) {
            case "DOCTOR" -> user.setDoctorNo(businessId);
            case "NURSE" -> user.setNurseNo(businessId);
            default -> user.setAdmissionNo(businessId);
        }
        assertTrue(sysUserService.save(user), "前置条件：待审核账号应写入成功");
        assertNotNull(user.getId(), "自增主键应回填");
        return user;
    }

    /** 走真实注册接口创建待审核账号，保证密码为真实 BCrypt 哈希 */
    private SysUser registerDoctor(String username, String doctorNo) throws Exception {
        mockMvc.perform(post("/register")
                        .param("username", username)
                        .param("password", PASSWORD)
                        .param("confirmPassword", PASSWORD)
                        .param("role", "DOCTOR")
                        .param("businessId", doctorNo))
                .andExpect(redirectedUrl("/login?registered"));
        SysUser pending = sysUserService.lambdaQuery().eq(SysUser::getUsername, username).one();
        assertNotNull(pending, "前置条件：注册应写入待审核账号");
        return pending;
    }

    private void createDoctor(String doctorNo) {
        Doctor doctor = new Doctor();
        doctor.setDoctorNo(doctorNo);
        doctor.setName("审核测试医生");
        doctor.setTitle("住院医师");
        assertTrue(doctorService.save(doctor), "前置条件：测试医生应创建成功");
    }
}

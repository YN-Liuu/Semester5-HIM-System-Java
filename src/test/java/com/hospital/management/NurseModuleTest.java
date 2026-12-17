package com.hospital.management;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Assistance;
import com.hospital.management.entity.Bed;
import com.hospital.management.entity.Nurse;
import com.hospital.management.entity.Surgery;
import com.hospital.management.entity.SysUser;
import com.hospital.management.service.AssistanceService;
import com.hospital.management.service.BedService;
import com.hospital.management.service.NurseService;
import com.hospital.management.service.SurgeryService;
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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 护士管理模块：角色授权与 CRUD 行为验证。
 * 写操作测试在事务中执行并自动回滚，临时数据统一使用 TNU / TBED / TAS 前缀。
 */
@SpringBootTest
@AutoConfigureMockMvc
class NurseModuleTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NurseService nurseService;

    @Autowired
    private BedService bedService;

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private AssistanceService assistanceService;

    @Autowired
    private SurgeryService surgeryService;

    // ================= 角色授权 =================

    @Test
    @DisplayName("未登录访问护士列表跳转登录页")
    void anonymousRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/nurses"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("ADMIN 可访问护士列表")
    void adminCanReadList() throws Exception {
        mockMvc.perform(get("/nurses").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("nurse/list"));
    }

    @Test
    @DisplayName("DOCTOR 可访问护士列表")
    void doctorCanReadList() throws Exception {
        mockMvc.perform(get("/nurses").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(view().name("nurse/list"));
    }

    @Test
    @DisplayName("NURSE 可访问护士列表")
    void nurseCanReadList() throws Exception {
        mockMvc.perform(get("/nurses").session(sessionOf("NURSE", "N001")))
                .andExpect(status().isOk())
                .andExpect(view().name("nurse/list"));
    }

    @Test
    @DisplayName("PATIENT 访问护士列表返回 403")
    void patientCannotReadList() throws Exception {
        mockMvc.perform(get("/nurses").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("ADMIN 可访问新增与编辑表单")
    void adminCanOpenForms() throws Exception {
        mockMvc.perform(get("/nurses/manage/new").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("nurse/form"));

        mockMvc.perform(get("/nurses/manage/edit/N006").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("nurse/form"));
    }

    @Test
    @DisplayName("DOCTOR 请求护士写接口全部 403")
    void doctorCannotManage() throws Exception {
        assertManageForbidden("DOCTOR", "D001");
    }

    @Test
    @DisplayName("NURSE 请求护士写接口全部 403")
    void nurseCannotManage() throws Exception {
        assertManageForbidden("NURSE", "N001");
    }

    @Test
    @DisplayName("PATIENT 请求护士管理接口全部 403")
    void patientCannotManage() throws Exception {
        assertManageForbidden("PATIENT", "ZY20261201001");
    }

    // ================= CRUD =================

    @Test
    @Transactional
    @DisplayName("新增护士成功，并提示后续绑定账号")
    void adminCanCreate() throws Exception {
        mockMvc.perform(post("/nurses/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("nurseNo", "TNU001")
                        .param("name", "测试护士甲")
                        .param("title", "护师")
                        .param("roomNo", "OR01"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/nurses"))
                .andExpect(flash().attribute("success", containsString("账号管理中绑定账号")));

        Nurse saved = nurseService.getById("TNU001");
        assertNotNull(saved, "新增护士应写入数据库");
        assertEquals("测试护士甲", saved.getName());
        assertEquals("OR01", saved.getRoomNo());
    }

    @Test
    @Transactional
    @DisplayName("新增护士时固定手术室留空，数据库存 NULL")
    void createWithBlankRoomStoresNull() throws Exception {
        mockMvc.perform(post("/nurses/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("nurseNo", "TNU002")
                        .param("name", "测试护士乙")
                        .param("title", "护士")
                        .param("roomNo", ""))
                .andExpect(redirectedUrl("/nurses"));

        assertNull(nurseService.getById("TNU002").getRoomNo(), "空手术室应存为 NULL");
    }

    @Test
    @Transactional
    @DisplayName("重复护士工号给出友好提示")
    void duplicateNurseNoShowsMessage() throws Exception {
        mockMvc.perform(post("/nurses/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("nurseNo", "N006")
                        .param("name", "重复测试")
                        .param("title", "护士"))
                .andExpect(redirectedUrl("/nurses/manage/new"))
                .andExpect(flash().attribute("error", containsString("已存在")));
    }

    @Test
    @Transactional
    @DisplayName("不存在的手术室编号不能保存")
    void nonexistentRoomIsRejected() throws Exception {
        mockMvc.perform(post("/nurses/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("nurseNo", "TNU003")
                        .param("name", "测试护士丙")
                        .param("title", "护士")
                        .param("roomNo", "OR-NOT-EXIST"))
                .andExpect(redirectedUrl("/nurses/manage/new"))
                .andExpect(flash().attribute("error", containsString("不存在")));

        assertNull(nurseService.getById("TNU003"), "校验失败不应写入记录");
    }

    @Test
    @Transactional
    @DisplayName("姓名为空时拒绝保存")
    void blankNameIsRejected() throws Exception {
        mockMvc.perform(post("/nurses/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("nurseNo", "TNU006")
                        .param("name", "   ")
                        .param("title", "护士"))
                .andExpect(redirectedUrl("/nurses/manage/new"))
                .andExpect(flash().attribute("error", containsString("姓名不能为空")));
    }

    @Test
    @Transactional
    @DisplayName("编辑姓名、职称成功")
    void adminCanUpdate() throws Exception {
        mockMvc.perform(post("/nurses/manage/edit")
                        .session(sessionOf("ADMIN", null))
                        .param("nurseNo", "N006")
                        .param("name", "唐悦改")
                        .param("title", "主管护师")
                        .param("roomNo", "OR02"))
                .andExpect(redirectedUrl("/nurses"))
                .andExpect(flash().attribute("success", containsString("修改成功")));

        Nurse updated = nurseService.getById("N006");
        assertEquals("唐悦改", updated.getName());
        assertEquals("主管护师", updated.getTitle());
        assertEquals("OR02", updated.getRoomNo());
    }

    @Test
    @Transactional
    @DisplayName("编辑时清空固定手术室，数据库实际变为 NULL")
    void clearRoomStoresNull() throws Exception {
        assertNotNull(nurseService.getById("N001").getRoomNo(), "前置条件：N001 应有固定手术室");

        mockMvc.perform(post("/nurses/manage/edit")
                        .session(sessionOf("ADMIN", null))
                        .param("nurseNo", "N001")
                        .param("name", "周秀兰")
                        .param("title", "主任护师")
                        .param("roomNo", ""))
                .andExpect(redirectedUrl("/nurses"));

        assertNull(nurseService.getById("N001").getRoomNo(), "清空后应为 SQL NULL");
    }

    @Test
    @Transactional
    @DisplayName("删除无任何关联的护士成功")
    void deleteUnreferencedNurse() throws Exception {
        Nurse nurse = new Nurse();
        nurse.setNurseNo("TNU010");
        nurse.setName("待删除护士");
        nurse.setTitle("护士");
        nurseService.save(nurse);

        mockMvc.perform(post("/nurses/manage/delete/TNU010").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/nurses"))
                .andExpect(flash().attribute("success", containsString("已删除")));

        assertNull(nurseService.getById("TNU010"), "删除后应查不到记录");
    }

    @Test
    @Transactional
    @DisplayName("删除被病床引用的护士失败并给出准确提示")
    void deleteNurseReferencedByBed() throws Exception {
        Nurse nurse = new Nurse();
        nurse.setNurseNo("TNU011");
        nurse.setName("负责病床护士");
        nurse.setTitle("护师");
        nurseService.save(nurse);

        Bed bed = new Bed();
        bed.setBedId("TBED001");
        bed.setWardNo("T-WARD1");
        bed.setBedNo("T-01");
        bed.setIsVacant(true);
        bed.setNurseNo("TNU011");
        bedService.save(bed);

        mockMvc.perform(post("/nurses/manage/delete/TNU011").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/nurses"))
                .andExpect(flash().attribute("error", containsString("仍负责 1 张病床")));

        assertNotNull(nurseService.getById("TNU011"), "被引用时不应删除成功");
    }

    @Test
    @Transactional
    @DisplayName("删除被登录账号引用的护士失败并给出准确提示")
    void deleteNurseReferencedByAccount() throws Exception {
        Nurse nurse = new Nurse();
        nurse.setNurseNo("TNU012");
        nurse.setName("有账号护士");
        nurse.setTitle("护师");
        nurseService.save(nurse);

        SysUser account = new SysUser();
        account.setUsername("tnu012_account");
        account.setPassword(existingAdminHash());
        account.setRole("NURSE");
        account.setNurseNo("TNU012");
        account.setStatus(1);
        sysUserService.save(account);

        mockMvc.perform(post("/nurses/manage/delete/TNU012").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/nurses"))
                .andExpect(flash().attribute("error", containsString("仍绑定 1 个登录账号")));

        assertNotNull(nurseService.getById("TNU012"), "被账号引用时不应删除成功");
    }

    @Test
    @Transactional
    @DisplayName("删除被手术协助记录引用的护士失败并给出准确提示")
    void deleteNurseReferencedByAssistance() throws Exception {
        Nurse nurse = new Nurse();
        nurse.setNurseNo("TNU013");
        nurse.setName("参与手术护士");
        nurse.setTitle("护师");
        nurseService.save(nurse);

        List<Surgery> surgeries = surgeryService.list(
                Wrappers.<Surgery>lambdaQuery().orderByAsc(Surgery::getSurgeryNo));
        assertFalse(surgeries.isEmpty(), "前置条件：应存在手术记录");

        Assistance assistance = new Assistance();
        assistance.setAssistanceNo("TAS001");
        assistance.setSurgeryNo(surgeries.get(0).getSurgeryNo());
        assistance.setNurseNo("TNU013");
        assistance.setRole("巡回护士");
        assistanceService.save(assistance);

        mockMvc.perform(post("/nurses/manage/delete/TNU013").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/nurses"))
                .andExpect(flash().attribute("error", containsString("仍有 1 条手术协助记录")));

        assertNotNull(nurseService.getById("TNU013"), "被协助记录引用时不应删除成功");
    }

    @Test
    @Transactional
    @DisplayName("删除不存在的护士给出友好提示")
    void deleteMissingNurseShowsMessage() throws Exception {
        mockMvc.perform(post("/nurses/manage/delete/NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/nurses"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    @Test
    @Transactional
    @DisplayName("编辑不存在的护士给出友好提示")
    void editMissingNurseShowsMessage() throws Exception {
        mockMvc.perform(get("/nurses/manage/edit/NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/nurses"))
                .andExpect(flash().attribute("error", containsString("不存在")));

        mockMvc.perform(post("/nurses/manage/edit").session(sessionOf("ADMIN", null))
                        .param("nurseNo", "NOT-EXIST")
                        .param("name", "任意")
                        .param("title", "任意"))
                .andExpect(redirectedUrl("/nurses"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    // ================= 工具方法 =================

    private String existingAdminHash() {
        SysUser admin = sysUserService.getOne(Wrappers.<SysUser>lambdaQuery().eq(SysUser::getUsername, "admin"));
        return admin == null ? "$2a$10$testplaceholder" : admin.getPassword();
    }

    private void assertManageForbidden(String role, String businessId) throws Exception {
        MockHttpSession session = sessionOf(role, businessId);

        mockMvc.perform(get("/nurses/manage/new").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(get("/nurses/manage/edit/N006").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/nurses/manage/save").session(session)
                        .param("nurseNo", "HACK001").param("name", "越权").param("title", "越权"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/nurses/manage/edit").session(session)
                        .param("nurseNo", "N006").param("name", "越权").param("title", "越权"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/nurses/manage/delete/N006").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    private MockHttpSession sessionOf(String role, String businessId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY,
                new LoginUser(1L, role.toLowerCase() + "_tester", role, businessId));
        return session;
    }
}

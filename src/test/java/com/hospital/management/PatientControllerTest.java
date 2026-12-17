package com.hospital.management;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Patient;
import com.hospital.management.service.BedService;
import com.hospital.management.service.PatientService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 患者管理模块：角色路由、数据范围、页面渲染与业务操作验证。
 * 写操作测试在事务中执行并自动回滚。
 */
@SpringBootTest
@AutoConfigureMockMvc
class PatientControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PatientService patientService;

    @Autowired
    private BedService bedService;

    // ================= 列表与数据范围 =================

    @Test
    @DisplayName("匿名访问患者列表跳转登录页")
    void anonymousRedirected() throws Exception {
        mockMvc.perform(get("/patients"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("ADMIN 看到全部 7 条住院记录")
    void adminSeesAllPatients() throws Exception {
        mockMvc.perform(get("/patients").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("patient/list"))
                .andExpect(model().attribute("patients", hasSize(7)))
                .andExpect(model().attribute("canManage", true));
    }

    @Test
    @DisplayName("DOCTOR 只看到本人经手患者")
    void doctorSeesScopedPatients() throws Exception {
        mockMvc.perform(get("/patients").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("patients", hasSize(1)))
                .andExpect(content().string(containsString("ZY20261205003")))
                .andExpect(content().string(not(containsString("ZY20261201001"))));
    }

    @Test
    @DisplayName("医生经手术协助记录关联的患者能够出现在列表中")
    void doctorSeesPatientViaAssistance() throws Exception {
        // D004 与 ZY20261201001 仅通过 assistance -> surgery 建立经手关系
        mockMvc.perform(get("/patients").session(sessionOf("DOCTOR", "D004")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("patients", hasSize(3)))
                .andExpect(content().string(containsString("ZY20261201001")));
    }

    @Test
    @DisplayName("NURSE 只看到本人负责床位上的在院患者")
    void nurseSeesOnlyOwnBedPatients() throws Exception {
        mockMvc.perform(get("/patients").session(sessionOf("NURSE", "N004")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("patients", hasSize(1)))
                .andExpect(content().string(containsString("ZY20261201001")))
                .andExpect(content().string(not(containsString("ZY20261203002"))));
    }

    @Test
    @DisplayName("NURSE 看不到未分床患者与已出院患者")
    void nurseExcludesUnassignedAndDischarged() throws Exception {
        mockMvc.perform(get("/patients").session(sessionOf("NURSE", "N004")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("ZY20261210006"))))
                .andExpect(content().string(not(containsString("ZY20261125004"))));
    }

    @Test
    @DisplayName("NURSE 没有任何负责床位时列表为空")
    void nurseWithoutBedsSeesEmpty() throws Exception {
        mockMvc.perform(get("/patients").session(sessionOf("NURSE", "N006")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("patients", hasSize(0)))
                .andExpect(content().string(containsString("暂无符合条件的住院记录")));
    }

    @Test
    @DisplayName("PATIENT 访问患者列表返回 403")
    void patientForbidden() throws Exception {
        mockMvc.perform(get("/patients").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    // ================= 详情数据范围二次校验 =================

    @Test
    @DisplayName("ADMIN 可查看任意患者详情")
    void adminSeesAnyDetail() throws Exception {
        mockMvc.perform(get("/patients/ZY20261203002").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("patient/detail"))
                .andExpect(content().string(containsString("王芳")));
    }

    @Test
    @DisplayName("DOCTOR 查看非经手患者详情被拒绝")
    void doctorCannotSeeOtherPatient() throws Exception {
        mockMvc.perform(get("/patients/ZY20261203002").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/patients"))
                .andExpect(flash().attribute("error", containsString("无权查看")));
    }

    @Test
    @DisplayName("DOCTOR 查看本人经手患者详情成功")
    void doctorSeesOwnPatient() throws Exception {
        mockMvc.perform(get("/patients/ZY20261205003").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("刘建国")));
    }

    @Test
    @DisplayName("NURSE 查看其他护士床位上的患者被拒绝")
    void nurseCannotSeeOtherNursePatient() throws Exception {
        mockMvc.perform(get("/patients/ZY20261203002").session(sessionOf("NURSE", "N004")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/patients"))
                .andExpect(flash().attribute("error", containsString("无权查看")));
    }

    @Test
    @DisplayName("NURSE 查看本人床位患者详情成功且不显示管理按钮")
    void nurseSeesOwnPatientReadOnly() throws Exception {
        mockMvc.perform(get("/patients/ZY20261201001").session(sessionOf("NURSE", "N004")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("李明宇")))
                .andExpect(content().string(not(containsString("确认转床"))))
                .andExpect(content().string(not(containsString("确认分床"))));
    }

    @Test
    @DisplayName("查看不存在的住院记录给出友好提示")
    void missingRecordHandled() throws Exception {
        mockMvc.perform(get("/patients/ZY-NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/patients"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    // ================= 管理入口权限 =================

    @Test
    @DisplayName("ADMIN 可打开发院登记表单与编辑表单")
    void adminOpensForms() throws Exception {
        mockMvc.perform(get("/patients/manage/new").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("patient/form"));

        mockMvc.perform(get("/patients/manage/edit/ZY20261201001").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("patient/form"));
    }

    @Test
    @DisplayName("DOCTOR、NURSE、PATIENT 访问患者管理接口全部 403")
    void nonAdminCannotManage() throws Exception {
        assertManageForbidden("DOCTOR", "D001");
        assertManageForbidden("NURSE", "N004");
        assertManageForbidden("PATIENT", "ZY20261201001");
    }

    // ================= 入院登记 =================

    @Test
    @Transactional
    @DisplayName("ADMIN 入院登记成功并生成住院号")
    void adminAdmitsPatient() throws Exception {
        long before = patientService.count();
        String today = LocalDate.now().toString();

        String location = mockMvc.perform(post("/patients/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("name", "新增测试患者")
                        .param("gender", "F")
                        .param("address", "测试地址")
                        .param("admissionDate", today)
                        .param("bedId", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("success", containsString("住院号为")))
                .andReturn().getResponse().getRedirectedUrl();

        assertNotNull(location);
        assertTrue(location.startsWith("/patients/ZY"), "实际跳转：" + location);
        assertEquals(before + 1, patientService.count());

        String admissionNo = location.substring("/patients/".length());
        Patient created = patientService.getById(admissionNo);
        assertNotNull(created);
        assertEquals("新增测试患者", created.getName());
        assertNull(created.getBedId(), "未选择床位时不应分床");
    }

    @Test
    @Transactional
    @DisplayName("入院登记失败时保留输入并提示")
    void admitValidationKeepsInput() throws Exception {
        mockMvc.perform(post("/patients/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("name", "缺日期患者")
                        .param("gender", "M")
                        .param("admissionDate", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("patient/form"))
                .andExpect(model().attribute("error", containsString("入院日期不能为空")))
                .andExpect(content().string(containsString("缺日期患者")));
    }

    @Test
    @Transactional
    @DisplayName("入院登记分配到已占用床位时提示失败")
    void admitOccupiedBedFails() throws Exception {
        long before = patientService.count();

        mockMvc.perform(post("/patients/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("name", "抢床患者")
                        .param("gender", "M")
                        .param("admissionDate", LocalDate.now().toString())
                        .param("bedId", "301-1"))
                .andExpect(status().isOk())
                .andExpect(view().name("patient/form"))
                .andExpect(model().attribute("error", containsString("已被占用")));

        assertEquals(before, patientService.count(), "失败后不应新增记录");
    }

    // ================= 修改基本信息 =================

    @Test
    @Transactional
    @DisplayName("编辑基本信息成功且不影响床位与住院日期")
    void editBasicInfo() throws Exception {
        Patient before = patientService.getById("ZY20261201001");

        mockMvc.perform(post("/patients/manage/edit")
                        .session(sessionOf("ADMIN", null))
                        .param("admissionNo", "ZY20261201001")
                        .param("name", "改名患者")
                        .param("gender", "F")
                        .param("address", "新地址"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("success", containsString("修改成功")));

        Patient after = patientService.getById("ZY20261201001");
        assertEquals("改名患者", after.getName());
        assertEquals("F", after.getGender());
        assertEquals("新地址", after.getAddress());
        assertEquals(before.getBedId(), after.getBedId(), "床位不应被修改");
        assertEquals(before.getAdmissionDate(), after.getAdmissionDate(), "入院日期不应被修改");
        assertEquals(before.getDischargeDate(), after.getDischargeDate(), "出院日期不应被修改");
    }

    // ================= 分床 / 转床 / 出院 =================

    @Test
    @Transactional
    @DisplayName("分床 POST 成功并占用床位")
    void assignBedPost() throws Exception {
        Patient patient = patientService.admit("待分床患者", "M", null, LocalDate.now(), null);

        mockMvc.perform(post("/patients/manage/assign-bed")
                        .session(sessionOf("ADMIN", null))
                        .param("admissionNo", patient.getAdmissionNo())
                        .param("bedId", "303-1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("success", containsString("分床成功")));

        assertEquals("303-1", patientService.getById(patient.getAdmissionNo()).getBedId());
        assertFalse(bedService.getById("303-1").getIsVacant());
    }

    @Test
    @Transactional
    @DisplayName("转床 POST 成功，旧床释放新床占用")
    void transferPost() throws Exception {
        Patient patient = patientService.admit("转床患者", "M", null, LocalDate.now(), "302-2");

        mockMvc.perform(post("/patients/manage/transfer")
                        .session(sessionOf("ADMIN", null))
                        .param("admissionNo", patient.getAdmissionNo())
                        .param("newBedId", "303-1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("success", containsString("转床成功")));

        assertEquals("303-1", patientService.getById(patient.getAdmissionNo()).getBedId());
        assertTrue(bedService.getById("302-2").getIsVacant(), "旧床应释放");
        assertFalse(bedService.getById("303-1").getIsVacant(), "新床应占用");
    }

    @Test
    @Transactional
    @DisplayName("出院 POST 成功，床位释放且历史床位保留")
    void dischargePost() throws Exception {
        Patient patient = patientService.admit("出院患者", "M", null, LocalDate.now().minusDays(3), "303-1");

        mockMvc.perform(post("/patients/manage/discharge")
                        .session(sessionOf("ADMIN", null))
                        .param("admissionNo", patient.getAdmissionNo())
                        .param("dischargeDate", LocalDate.now().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("success", containsString("出院办理成功")));

        Patient after = patientService.getById(patient.getAdmissionNo());
        assertNotNull(after.getDischargeDate());
        assertEquals("303-1", after.getBedId(), "出院后床位信息应保留");
        assertTrue(bedService.getById("303-1").getIsVacant(), "床位应释放");
    }

    // ================= 页面渲染 =================

    @Test
    @DisplayName("已出院患者详情不显示分床、转床、出院入口")
    void dischargedDetailHasNoBedActions() throws Exception {
        mockMvc.perform(get("/patients/ZY20261125004").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("确认转床"))))
                .andExpect(content().string(not(containsString("确认分床"))))
                .andExpect(content().string(not(containsString("办理出院"))))
                .andExpect(content().string(containsString("不可再分床、转床或重复出院")));
    }

    @Test
    @DisplayName("在院未分床患者详情显示分床入口")
    void unassignedDetailShowsAssign() throws Exception {
        mockMvc.perform(get("/patients/ZY20261210006").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("确认分床")))
                .andExpect(content().string(not(containsString("确认转床"))));
    }

    @Test
    @DisplayName("删除入口带住院号复用风险提示")
    void deleteConfirmMentionsReuseRisk() throws Exception {
        mockMvc.perform(get("/patients").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("不可恢复")))
                .andExpect(content().string(containsString("复用")));
    }

    @Test
    @DisplayName("有业务关联的患者删除失败并提示原因")
    void deleteReferencedFails() throws Exception {
        mockMvc.perform(post("/patients/manage/delete/ZY20261125004").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("error", containsString("无法删除")))
                .andExpect(flash().attribute("error", containsString("诊断书")));

        assertNotNull(patientService.getById("ZY20261125004"), "被引用记录不应被删除");
    }

    // ================= 工具方法 =================

    private void assertManageForbidden(String role, String businessId) throws Exception {
        MockHttpSession session = sessionOf(role, businessId);

        mockMvc.perform(get("/patients/manage/new").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/patients/manage/save").session(session)
                        .param("name", "越权").param("gender", "M")
                        .param("admissionDate", LocalDate.now().toString()))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/patients/manage/edit").session(session)
                        .param("admissionNo", "ZY20261201001").param("name", "越权")
                        .param("gender", "M"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/patients/manage/assign-bed").session(session)
                        .param("admissionNo", "ZY20261210006").param("bedId", "303-1"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/patients/manage/transfer").session(session)
                        .param("admissionNo", "ZY20261201001").param("newBedId", "302-2"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/patients/manage/discharge").session(session)
                        .param("admissionNo", "ZY20261201001")
                        .param("dischargeDate", LocalDate.now().toString()))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/patients/manage/delete/ZY20261125004").session(session))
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

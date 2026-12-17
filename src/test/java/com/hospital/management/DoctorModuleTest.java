package com.hospital.management;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Assistance;
import com.hospital.management.entity.Diagnosis;
import com.hospital.management.entity.Doctor;
import com.hospital.management.entity.Patient;
import com.hospital.management.entity.Prescription;
import com.hospital.management.entity.Surgery;
import com.hospital.management.entity.SysUser;
import com.hospital.management.service.AssistanceService;
import com.hospital.management.service.DiagnosisService;
import com.hospital.management.service.DoctorService;
import com.hospital.management.service.PatientService;
import com.hospital.management.service.PrescriptionService;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 医生管理模块：角色授权与 CRUD 行为验证。
 * 写操作测试在事务中执行并自动回滚，临时数据统一使用 TDR / TSG / TDG / TPR / TAS 前缀。
 */
@SpringBootTest
@AutoConfigureMockMvc
class DoctorModuleTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DoctorService doctorService;

    @Autowired
    private SurgeryService surgeryService;

    @Autowired
    private DiagnosisService diagnosisService;

    @Autowired
    private PrescriptionService prescriptionService;

    @Autowired
    private AssistanceService assistanceService;

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private PatientService patientService;

    // ================= 角色授权 =================

    @Test
    @DisplayName("未登录访问医生列表跳转登录页")
    void anonymousRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/doctors"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("ADMIN 可访问医生列表")
    void adminCanReadList() throws Exception {
        mockMvc.perform(get("/doctors").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("doctor/list"));
    }

    @Test
    @DisplayName("DOCTOR 可访问医生列表")
    void doctorCanReadList() throws Exception {
        mockMvc.perform(get("/doctors").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(view().name("doctor/list"));
    }

    @Test
    @DisplayName("NURSE 可访问医生列表")
    void nurseCanReadList() throws Exception {
        mockMvc.perform(get("/doctors").session(sessionOf("NURSE", "N001")))
                .andExpect(status().isOk())
                .andExpect(view().name("doctor/list"));
    }

    @Test
    @DisplayName("PATIENT 访问医生列表返回 403")
    void patientCannotReadList() throws Exception {
        mockMvc.perform(get("/doctors").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("ADMIN 可访问新增与编辑表单")
    void adminCanOpenForms() throws Exception {
        mockMvc.perform(get("/doctors/manage/new").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("doctor/form"));

        mockMvc.perform(get("/doctors/manage/edit/D001").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("doctor/form"));
    }

    @Test
    @DisplayName("DOCTOR 请求医生写接口全部 403")
    void doctorCannotManage() throws Exception {
        assertManageForbidden("DOCTOR", "D001");
    }

    @Test
    @DisplayName("NURSE 请求医生写接口全部 403")
    void nurseCannotManage() throws Exception {
        assertManageForbidden("NURSE", "N001");
    }

    @Test
    @DisplayName("PATIENT 请求医生管理接口全部 403")
    void patientCannotManage() throws Exception {
        assertManageForbidden("PATIENT", "ZY20261201001");
    }

    // ================= 新增校验 =================

    @Test
    @Transactional
    @DisplayName("新增医生成功，并提示后续绑定账号")
    void adminCanCreate() throws Exception {
        mockMvc.perform(post("/doctors/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("doctorNo", "TDR900")
                        .param("name", "测试医生甲")
                        .param("title", "主治医师"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("success", containsString("账号管理中绑定账号")));

        Doctor saved = doctorService.getById("TDR900");
        assertNotNull(saved, "新增医生应写入数据库");
        assertEquals("测试医生甲", saved.getName());
        assertEquals("主治医师", saved.getTitle());
    }

    @Test
    @Transactional
    @DisplayName("重复医生工号给出友好提示")
    void duplicateDoctorNoShowsMessage() throws Exception {
        mockMvc.perform(post("/doctors/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("doctorNo", "D001")
                        .param("name", "重复医生")
                        .param("title", "医师"))
                .andExpect(redirectedUrl("/doctors/manage/new"))
                .andExpect(flash().attribute("error", containsString("已存在")));
    }

    @Test
    @Transactional
    @DisplayName("工号为空被拒绝")
    void blankDoctorNoRejected() throws Exception {
        mockMvc.perform(post("/doctors/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("doctorNo", "   ")
                        .param("name", "医生")
                        .param("title", "医师"))
                .andExpect(redirectedUrl("/doctors/manage/new"))
                .andExpect(flash().attribute("error", containsString("医生工号不能为空")));
    }

    @Test
    @Transactional
    @DisplayName("姓名为空被拒绝")
    void blankNameRejected() throws Exception {
        mockMvc.perform(post("/doctors/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("doctorNo", "TDR901")
                        .param("name", "  ")
                        .param("title", "医师"))
                .andExpect(redirectedUrl("/doctors/manage/new"))
                .andExpect(flash().attribute("error", containsString("姓名不能为空")));
        assertNull(doctorService.getById("TDR901"));
    }

    @Test
    @Transactional
    @DisplayName("职称为空被拒绝")
    void blankTitleRejected() throws Exception {
        mockMvc.perform(post("/doctors/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("doctorNo", "TDR902")
                        .param("name", "医生")
                        .param("title", " "))
                .andExpect(redirectedUrl("/doctors/manage/new"))
                .andExpect(flash().attribute("error", containsString("职称不能为空")));
    }

    @Test
    @Transactional
    @DisplayName("工号超过 20 字符被拒绝")
    void doctorNoTooLongRejected() throws Exception {
        mockMvc.perform(post("/doctors/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("doctorNo", "T".repeat(21))
                        .param("name", "医生")
                        .param("title", "医师"))
                .andExpect(redirectedUrl("/doctors/manage/new"))
                .andExpect(flash().attribute("error", containsString("医生工号长度不能超过 20")));
    }

    @Test
    @Transactional
    @DisplayName("姓名超过 50 字符被拒绝")
    void nameTooLongRejected() throws Exception {
        mockMvc.perform(post("/doctors/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("doctorNo", "TDR903")
                        .param("name", "名".repeat(51))
                        .param("title", "医师"))
                .andExpect(redirectedUrl("/doctors/manage/new"))
                .andExpect(flash().attribute("error", containsString("姓名长度不能超过 50")));
    }

    @Test
    @Transactional
    @DisplayName("职称超过 30 字符被拒绝")
    void titleTooLongRejected() throws Exception {
        mockMvc.perform(post("/doctors/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("doctorNo", "TDR904")
                        .param("name", "医生")
                        .param("title", "职".repeat(31)))
                .andExpect(redirectedUrl("/doctors/manage/new"))
                .andExpect(flash().attribute("error", containsString("职称长度不能超过 30")));
    }

    // ================= 编辑 =================

    @Test
    @Transactional
    @DisplayName("编辑姓名成功")
    void updateNameSuccess() throws Exception {
        createDoctor("TDR910", "原名", "住院医师");

        mockMvc.perform(post("/doctors/manage/edit")
                        .session(sessionOf("ADMIN", null))
                        .param("doctorNo", "TDR910")
                        .param("name", "改名后")
                        .param("title", "住院医师"))
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("success", containsString("修改成功")));

        assertEquals("改名后", doctorService.getById("TDR910").getName());
    }

    @Test
    @Transactional
    @DisplayName("编辑职称成功")
    void updateTitleSuccess() throws Exception {
        createDoctor("TDR911", "医生", "住院医师");

        mockMvc.perform(post("/doctors/manage/edit")
                        .session(sessionOf("ADMIN", null))
                        .param("doctorNo", "TDR911")
                        .param("name", "医生")
                        .param("title", "主任医师"))
                .andExpect(redirectedUrl("/doctors"));

        assertEquals("主任医师", doctorService.getById("TDR911").getTitle());
    }

    @Test
    @Transactional
    @DisplayName("编辑时 updated_at 由数据库维护，不被旧值覆盖")
    void updatedAtMaintainedByDatabase() throws Exception {
        createDoctor("TDR920", "时间戳医生", "住院医师");
        LocalDateTime baseline = LocalDateTime.of(2020, 1, 1, 0, 0, 0);
        doctorService.update(Wrappers.<Doctor>lambdaUpdate()
                .eq(Doctor::getDoctorNo, "TDR920")
                .set(Doctor::getUpdatedAt, baseline));
        assertEquals(baseline, doctorService.getById("TDR920").getUpdatedAt(), "前置条件：更新时间应被置为 2020 年");

        mockMvc.perform(post("/doctors/manage/edit")
                        .session(sessionOf("ADMIN", null))
                        .param("doctorNo", "TDR920")
                        .param("name", "时间戳医生改")
                        .param("title", "主治医师"))
                .andExpect(redirectedUrl("/doctors"));

        Doctor updated = doctorService.getById("TDR920");
        assertTrue(updated.getUpdatedAt().isAfter(baseline),
                "更新后 updated_at 应由数据库刷新，实际为 " + updated.getUpdatedAt());
    }

    @Test
    @Transactional
    @DisplayName("编辑不存在的医生给出友好提示")
    void editMissingDoctorShowsMessage() throws Exception {
        mockMvc.perform(get("/doctors/manage/edit/NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("error", containsString("不存在")));

        mockMvc.perform(post("/doctors/manage/edit").session(sessionOf("ADMIN", null))
                        .param("doctorNo", "NOT-EXIST")
                        .param("name", "任意")
                        .param("title", "任意"))
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    // ================= 删除 =================

    @Test
    @Transactional
    @DisplayName("删除无关联临时医生成功")
    void deleteUnreferencedDoctor() throws Exception {
        createDoctor("TDR930", "待删除医生", "住院医师");

        mockMvc.perform(post("/doctors/manage/delete/TDR930").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("success", containsString("已删除")));

        assertNull(doctorService.getById("TDR930"));
    }

    @Test
    @Transactional
    @DisplayName("删除不存在的医生给出友好提示")
    void deleteMissingDoctorShowsMessage() throws Exception {
        mockMvc.perform(post("/doctors/manage/delete/NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    @Test
    @Transactional
    @DisplayName("被 surgery 引用时无法删除")
    void deleteBlockedBySurgery() throws Exception {
        createDoctor("TDR931", "有手术医生", "主治医师");

        Surgery surgery = new Surgery();
        surgery.setSurgeryNo("TSG001");
        surgery.setType("测试手术");
        surgery.setSurgeryDate(LocalDate.now());
        surgery.setCost(BigDecimal.ZERO);
        surgery.setRoomNo("OR01");
        surgery.setDoctorNo("TDR931");
        surgery.setAdmissionNo(firstAdmissionNo());
        surgeryService.save(surgery);

        mockMvc.perform(post("/doctors/manage/delete/TDR931").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("error", containsString("仍有 1 台主刀手术")));

        assertNotNull(doctorService.getById("TDR931"));
    }

    @Test
    @Transactional
    @DisplayName("被 diagnosis 引用时无法删除")
    void deleteBlockedByDiagnosis() throws Exception {
        createDoctor("TDR932", "有诊断医生", "主治医师");

        Diagnosis diagnosis = new Diagnosis();
        diagnosis.setDiagnosisNo("TDG001");
        diagnosis.setDepartment("测试科");
        diagnosis.setDiagnosisText("测试诊断");
        diagnosis.setDiagnosisDate(LocalDateTime.now());
        diagnosis.setDoctorNo("TDR932");
        diagnosis.setAdmissionNo(firstAdmissionNo());
        diagnosisService.save(diagnosis);

        mockMvc.perform(post("/doctors/manage/delete/TDR932").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("error", containsString("仍出具 1 份诊断书")));

        assertNotNull(doctorService.getById("TDR932"));
    }

    @Test
    @Transactional
    @DisplayName("被 prescription 引用时无法删除")
    void deleteBlockedByPrescription() throws Exception {
        createDoctor("TDR933", "有处方医生", "主治医师");

        Prescription prescription = new Prescription();
        prescription.setPrescriptionNo("TPR001");
        prescription.setDrugName("测试药品");
        prescription.setSpec("");
        prescription.setQuantity(1);
        prescription.setCost(BigDecimal.ZERO);
        prescription.setAdmissionNo(firstAdmissionNo());
        prescription.setDoctorNo("TDR933");
        prescriptionService.save(prescription);

        mockMvc.perform(post("/doctors/manage/delete/TDR933").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("error", containsString("仍开具 1 张处方")));

        assertNotNull(doctorService.getById("TDR933"));
    }

    @Test
    @Transactional
    @DisplayName("被 assistance 引用时无法删除")
    void deleteBlockedByAssistance() throws Exception {
        createDoctor("TDR934", "有协助医生", "主治医师");

        List<Surgery> surgeries = surgeryService.list(
                Wrappers.<Surgery>lambdaQuery().orderByAsc(Surgery::getSurgeryNo));
        assertFalse(surgeries.isEmpty(), "前置条件：应存在手术记录");

        Assistance assistance = new Assistance();
        assistance.setAssistanceNo("TAS901");
        assistance.setSurgeryNo(surgeries.get(0).getSurgeryNo());
        assistance.setDoctorNo("TDR934");
        assistance.setRole("一助");
        assistanceService.save(assistance);

        mockMvc.perform(post("/doctors/manage/delete/TDR934").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("error", containsString("仍有 1 条手术协助记录")));

        assertNotNull(doctorService.getById("TDR934"));
    }

    @Test
    @Transactional
    @DisplayName("被 sys_user 绑定时无法删除")
    void deleteBlockedByAccount() throws Exception {
        createDoctor("TDR935", "有账号医生", "主治医师");

        SysUser account = new SysUser();
        account.setUsername("tdr935_account");
        account.setPassword(existingAdminHash());
        account.setRole("DOCTOR");
        account.setDoctorNo("TDR935");
        account.setStatus(1);
        sysUserService.save(account);

        mockMvc.perform(post("/doctors/manage/delete/TDR935").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("error", containsString("仍绑定 1 个登录账号")));

        assertNotNull(doctorService.getById("TDR935"));
    }

    @Test
    @Transactional
    @DisplayName("多种关联同时存在时一次性列出全部原因")
    void deleteBlockedByMultipleReferences() throws Exception {
        // D001：1 台手术、2 份诊断书、1 张处方、1 个登录账号
        mockMvc.perform(post("/doctors/manage/delete/D001").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/doctors"))
                .andExpect(flash().attribute("error", containsString("台主刀手术")))
                .andExpect(flash().attribute("error", containsString("份诊断书")))
                .andExpect(flash().attribute("error", containsString("张处方")))
                .andExpect(flash().attribute("error", containsString("个登录账号")));

        assertNotNull(doctorService.getById("D001"), "初始化医生不应被删除");
    }

    // ================= 工具方法 =================

    private void createDoctor(String doctorNo, String name, String title) {
        Doctor doctor = new Doctor();
        doctor.setDoctorNo(doctorNo);
        doctor.setName(name);
        doctor.setTitle(title);
        doctorService.save(doctor);
    }

    private String firstAdmissionNo() {
        List<Patient> patients = patientService.list(
                Wrappers.<Patient>lambdaQuery().orderByAsc(Patient::getAdmissionNo));
        assertFalse(patients.isEmpty(), "前置条件：应存在住院记录");
        return patients.get(0).getAdmissionNo();
    }

    private String existingAdminHash() {
        SysUser admin = sysUserService.getOne(Wrappers.<SysUser>lambdaQuery().eq(SysUser::getUsername, "admin"));
        return admin == null ? "$2a$10$testplaceholder" : admin.getPassword();
    }

    private void assertManageForbidden(String role, String businessId) throws Exception {
        MockHttpSession session = sessionOf(role, businessId);

        mockMvc.perform(get("/doctors/manage/new").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(get("/doctors/manage/edit/D001").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/doctors/manage/save").session(session)
                        .param("doctorNo", "HACK001").param("name", "越权").param("title", "越权"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/doctors/manage/edit").session(session)
                        .param("doctorNo", "D001").param("name", "越权").param("title", "越权"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/doctors/manage/delete/D001").session(session))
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

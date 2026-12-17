package com.hospital.management;

import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Diagnosis;
import com.hospital.management.service.DiagnosisService;
import com.hospital.management.service.DoctorService;
import com.hospital.management.service.PatientService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
 * 诊断管理测试：只读权限、数据范围、详情二次校验，以及 ADMIN 新增/编辑与业务校验。
 * 写操作测试使用事务回滚，避免污染 7 条初始化诊断数据。
 */
@SpringBootTest
@AutoConfigureMockMvc
class DiagnosisControllerTest {

    private static final DateTimeFormatter INPUT_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DiagnosisService diagnosisService;

    @Autowired
    private PatientService patientService;

    @Autowired
    private DoctorService doctorService;

    // ================= 列表权限与数据范围 =================

    @Test
    @DisplayName("匿名访问诊断列表跳转登录页")
    void anonymousRedirected() throws Exception {
        mockMvc.perform(get("/diagnoses"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("ADMIN 能查看全部 7 条诊断记录")
    void adminSeesAllDiagnoses() throws Exception {
        mockMvc.perform(get("/diagnoses").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("diagnosis/list"))
                .andExpect(model().attribute("diagnoses", hasSize(7)))
                .andExpect(model().attribute("canManage", true))
                .andExpect(model().attribute("activeMenu", "diagnoses"))
                .andExpect(content().string(containsString("DG20261203002")))
                .andExpect(content().string(containsString("王芳")))
                .andExpect(content().string(containsString("李文静")))
                .andExpect(content().string(containsString("新增诊断")));
    }

    @Test
    @DisplayName("DOCTOR 只能看到本人开具的诊断")
    void doctorSeesOnlyOwnDiagnoses() throws Exception {
        mockMvc.perform(get("/diagnoses").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("diagnoses", hasSize(2)))
                .andExpect(model().attribute("canManage", false))
                .andExpect(content().string(containsString("DG20261205003")))
                .andExpect(content().string(containsString("DG20261207004")))
                .andExpect(content().string(not(containsString("DG20261201001"))))
                .andExpect(content().string(not(containsString("DG20261203002"))))
                .andExpect(content().string(not(containsString("新增诊断"))));
    }

    @Test
    @DisplayName("DOCTOR 不能通过 admissionNo 筛选突破权限范围")
    void doctorCannotBypassScopeViaAdmissionNo() throws Exception {
        mockMvc.perform(get("/diagnoses")
                        .param("admissionNo", "ZY20261125004")
                        .session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("diagnoses", hasSize(0)))
                .andExpect(content().string(containsString("暂无符合条件的诊断记录")))
                .andExpect(content().string(not(containsString("DG20261125006"))));
    }

    @Test
    @DisplayName("DOCTOR 传入其他医生工号筛选时返回空结果")
    void doctorCannotBypassScopeViaDoctorNo() throws Exception {
        mockMvc.perform(get("/diagnoses")
                        .param("doctorNo", "D002")
                        .session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("diagnoses", hasSize(0)))
                .andExpect(content().string(containsString("医生只能按本人工号筛选诊断记录")))
                .andExpect(content().string(not(containsString("DG20261203002"))));
    }

    @Test
    @DisplayName("NURSE 访问诊断列表返回 403")
    void nurseForbidden() throws Exception {
        mockMvc.perform(get("/diagnoses").session(sessionOf("NURSE", "N001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("PATIENT 访问诊断列表返回 403")
    void patientForbidden() throws Exception {
        mockMvc.perform(get("/diagnoses").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    // ================= 详情与二次校验 =================

    @Test
    @DisplayName("ADMIN 可以查看任意有效诊断详情")
    void adminSeesAnyDetail() throws Exception {
        mockMvc.perform(get("/diagnoses/DG20261203002").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("diagnosis/detail"))
                .andExpect(model().attribute("canManage", true))
                .andExpect(model().attribute("activeMenu", "diagnoses"))
                .andExpect(content().string(containsString("宫内妊娠足月，胎心监护正常。")))
                .andExpect(content().string(containsString("王芳")))
                .andExpect(content().string(containsString("李文静")))
                .andExpect(content().string(containsString("副主任医师")))
                .andExpect(content().string(containsString("在院")))
                .andExpect(content().string(containsString("编辑诊断")));
    }

    @Test
    @DisplayName("ADMIN 查看已出院患者诊断详情显示已出院状态")
    void adminSeesDischargedPatientDetail() throws Exception {
        mockMvc.perform(get("/diagnoses/DG20261206007").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("陈秀珍")))
                .andExpect(content().string(containsString("赵敏")))
                .andExpect(content().string(containsString("已出院")))
                .andExpect(content().string(containsString("骨折术后切口愈合良好")));
    }

    @Test
    @DisplayName("DOCTOR 可以查看本人开具的诊断详情")
    void doctorSeesOwnDetail() throws Exception {
        mockMvc.perform(get("/diagnoses/DG20261205003").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(view().name("diagnosis/detail"))
                .andExpect(content().string(containsString("刘建国")))
                .andExpect(content().string(containsString("胆囊结石伴慢性胆囊炎。")))
                .andExpect(content().string(not(containsString("编辑诊断"))));
    }

    @Test
    @DisplayName("DOCTOR 不能查看其他医生的诊断详情")
    void doctorCannotViewOtherDoctorDetail() throws Exception {
        mockMvc.perform(get("/diagnoses/DG20261203002").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/diagnoses"))
                .andExpect(flash().attribute("error", containsString("无权查看")));
    }

    @Test
    @DisplayName("不存在的诊断编号重定向列表并提示")
    void missingDiagnosisHandled() throws Exception {
        mockMvc.perform(get("/diagnoses/DG-NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/diagnoses"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    // ================= 侧栏入口 =================

    @Test
    @DisplayName("ADMIN 首页侧栏显示诊断入口")
    void sidebarShowsForAdmin() throws Exception {
        mockMvc.perform(get("/").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("诊断管理")))
                .andExpect(content().string(containsString("href=\"/diagnoses\"")));
    }

    @Test
    @DisplayName("DOCTOR 首页侧栏显示诊断入口")
    void sidebarShowsForDoctor() throws Exception {
        mockMvc.perform(get("/").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("诊断管理")))
                .andExpect(content().string(containsString("href=\"/diagnoses\"")));
    }

    @Test
    @DisplayName("NURSE 首页侧栏不显示诊断入口")
    void sidebarHiddenForNurse() throws Exception {
        mockMvc.perform(get("/").session(sessionOf("NURSE", "N001")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("诊断管理"))));
    }

    @Test
    @DisplayName("PATIENT 首页侧栏不显示诊断入口")
    void sidebarHiddenForPatient() throws Exception {
        mockMvc.perform(get("/").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("诊断管理"))));
    }

    // ================= 管理页面权限 =================

    @Test
    @DisplayName("匿名访问新增诊断页面跳转登录页")
    void anonymousCreateRedirected() throws Exception {
        mockMvc.perform(get("/diagnoses/manage/new"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("ADMIN 可以打开新增诊断页面")
    void adminCanOpenCreatePage() throws Exception {
        mockMvc.perform(get("/diagnoses/manage/new").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("diagnosis/form"))
                .andExpect(model().attribute("diagnosisMode", "create"))
                .andExpect(model().attribute("patients", hasSize(7)))
                .andExpect(model().attribute("doctors", hasSize(6)))
                .andExpect(content().string(containsString("新增诊断")))
                .andExpect(content().string(containsString("请选择患者住院记录")));
    }

    @Test
    @DisplayName("ADMIN 可以打开编辑诊断页面")
    void adminCanOpenEditPage() throws Exception {
        mockMvc.perform(get("/diagnoses/manage/edit/DG20261205003")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("diagnosis/form"))
                .andExpect(model().attribute("diagnosisMode", "edit"))
                .andExpect(content().string(containsString("诊断编号不可修改")))
                .andExpect(content().string(containsString("患者关联不可修改")))
                .andExpect(content().string(containsString("医生关联不可修改")))
                .andExpect(content().string(containsString("刘建国")))
                .andExpect(content().string(containsString("陈建国")));
    }

    @Test
    @DisplayName("DOCTOR 访问新增、编辑页面及提交请求均返回 403")
    void doctorForbiddenManage() throws Exception {
        MockHttpSession doctor = sessionOf("DOCTOR", "D001");

        mockMvc.perform(get("/diagnoses/manage/new").session(doctor))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(get("/diagnoses/manage/edit/DG20261205003").session(doctor))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(createRequest("TDG-FORBIDDEN", "ZY20261201001", "D003",
                        "测试科", "测试", "2026-12-10T10:00").session(doctor))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(editRequest("DG20261205003", "普外科", "测试", "2026-12-06T10:00")
                        .session(doctor))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("NURSE、PATIENT 访问新增诊断页面返回 403")
    void nurseAndPatientForbiddenManage() throws Exception {
        mockMvc.perform(get("/diagnoses/manage/new").session(sessionOf("NURSE", "N001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(get("/diagnoses/manage/new")
                        .session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("诊断管理路径仅 ADMIN 允许")
    void managePathAdminOnly() throws Exception {
        mockMvc.perform(get("/diagnoses/manage/new").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/diagnoses/manage/save").session(sessionOf("NURSE", "N001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(get("/diagnoses/manage/new").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("diagnosis/form"));
    }

    // ================= 新增业务校验 =================

    @Test
    @Transactional
    @DisplayName("ADMIN 正常新增诊断成功")
    void adminCreatesDiagnosis() throws Exception {
        mockMvc.perform(createRequest("TDG8300001", "ZY20261201001", "D003",
                        "测试科", "新增诊断测试", "2026-12-10T10:00")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/diagnoses/TDG8300001"))
                .andExpect(flash().attribute("success", containsString("新增成功")));

        Diagnosis created = diagnosisService.getById("TDG8300001");
        assertNotNull(created);
        assertEquals("测试科", created.getDepartment());
        assertEquals("新增诊断测试", created.getDiagnosisText());
        assertEquals("ZY20261201001", created.getAdmissionNo());
        assertEquals("D003", created.getDoctorNo());
    }

    @Test
    @DisplayName("新增时诊断编号重复被拒绝")
    void duplicateDiagnosisNoRejected() throws Exception {
        assertCreateRejected(createRequest("DG20261201001", "ZY20261201001", "D003",
                "测试科", "测试", "2026-12-10T10:00"), "已存在");
    }

    @Test
    @DisplayName("新增时诊断编号超长被拒绝")
    void diagnosisNoTooLongRejected() throws Exception {
        assertCreateRejected(createRequest("D".repeat(21), "ZY20261201001", "D003",
                "测试科", "测试", "2026-12-10T10:00"), "长度不能超过 20");
    }

    @Test
    @DisplayName("新增时患者不存在被拒绝")
    void patientMissingRejected() throws Exception {
        assertCreateRejected(createRequest("TDG8300002", "ZY-NOT-EXIST", "D003",
                "测试科", "测试", "2026-12-10T10:00"), "不存在");
    }

    @Test
    @DisplayName("新增时医生不存在被拒绝")
    void doctorMissingRejected() throws Exception {
        assertCreateRejected(createRequest("TDG8300003", "ZY20261201001", "D-NOT-EXIST",
                "测试科", "测试", "2026-12-10T10:00"), "不存在");
    }

    @Test
    @DisplayName("新增时科别为空或超长被拒绝")
    void departmentValidationRejected() throws Exception {
        assertCreateRejected(createRequest("TDG8300004", "ZY20261201001", "D003",
                "", "测试", "2026-12-10T10:00"), "科别不能为空");
        assertCreateRejected(createRequest("TDG8300005", "ZY20261201001", "D003",
                "科".repeat(31), "测试", "2026-12-10T10:00"), "长度不能超过 30");
    }

    @Test
    @DisplayName("新增时诊断结论为空或超长被拒绝")
    void diagnosisTextValidationRejected() throws Exception {
        assertCreateRejected(createRequest("TDG8300006", "ZY20261201001", "D003",
                "测试科", "", "2026-12-10T10:00"), "诊断结论不能为空");
        assertCreateRejected(createRequest("TDG8300007", "ZY20261201001", "D003",
                "测试科", "诊".repeat(501), "2026-12-10T10:00"), "长度不能超过 500");
    }

    @Test
    @DisplayName("新增时诊断日期为空被拒绝")
    void diagnosisDateBlankRejected() throws Exception {
        assertCreateRejected(createRequest("TDG8300008", "ZY20261201001", "D003",
                "测试科", "测试", ""), "诊断日期时间不能为空");
    }

    @Test
    @DisplayName("新增时未来诊断日期被拒绝")
    void futureDiagnosisDateRejected() throws Exception {
        String future = LocalDateTime.now().plusDays(1).format(INPUT_FORMATTER);
        assertCreateRejected(createRequest("TDG8300009", "ZY20261201001", "D003",
                "测试科", "测试", future), "未来");
    }

    @Test
    @DisplayName("新增时诊断日期早于入院日期被拒绝")
    void diagnosisDateBeforeAdmissionRejected() throws Exception {
        assertCreateRejected(createRequest("TDG8300010", "ZY20261201001", "D003",
                "测试科", "测试", "2026-11-30T10:00"), "早于入院日期");
    }

    @Test
    @DisplayName("新增时已出院患者诊断日期晚于出院日期被拒绝")
    void diagnosisDateAfterDischargeRejected() throws Exception {
        assertCreateRejected(createRequest("TDG8300011", "ZY20261125004", "D004",
                "测试科", "测试", "2026-12-07T10:00"), "晚于出院日期");
    }

    @Test
    @Transactional
    @DisplayName("入院当天允许新增诊断")
    void admissionDayAllowed() throws Exception {
        mockMvc.perform(createRequest("TDG8300012", "ZY20261201001", "D003",
                        "测试科", "入院当天诊断", "2026-12-01T08:00")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/diagnoses/TDG8300012"));
        assertNotNull(diagnosisService.getById("TDG8300012"));
    }

    @Test
    @Transactional
    @DisplayName("出院当天 23:59 允许新增诊断")
    void dischargeDayAllowed() throws Exception {
        mockMvc.perform(createRequest("TDG8300013", "ZY20261125004", "D004",
                        "测试科", "出院当天诊断", "2026-12-06T23:59")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/diagnoses/TDG8300013"));
        assertNotNull(diagnosisService.getById("TDG8300013"));
    }

    // ================= 编辑业务校验 =================

    @Test
    @Transactional
    @DisplayName("ADMIN 正常编辑诊断成功")
    void adminEditsDiagnosis() throws Exception {
        mockMvc.perform(editRequest("DG20261205003", "普外科（修订）",
                        "修订后的诊断结论", "2026-12-06T10:00")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/diagnoses/DG20261205003"))
                .andExpect(flash().attribute("success", containsString("修改成功")));

        Diagnosis updated = diagnosisService.getById("DG20261205003");
        assertNotNull(updated);
        assertEquals("普外科（修订）", updated.getDepartment());
        assertEquals("修订后的诊断结论", updated.getDiagnosisText());
        assertEquals("ZY20261205003", updated.getAdmissionNo());
        assertEquals("D001", updated.getDoctorNo());
    }

    @Test
    @DisplayName("编辑不存在的诊断编号提示不存在")
    void editMissingDiagnosisRejected() throws Exception {
        mockMvc.perform(editRequest("DG-NOT-EXIST", "测试科", "测试", "2026-12-10T10:00")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/diagnoses"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    @Test
    @DisplayName("编辑后诊断日期违反住院区间被拒绝")
    void editDateOutsideStayRejected() throws Exception {
        mockMvc.perform(editRequest("DG20261205003", "普外科",
                        "违反住院区间的修改", "2026-12-04T10:00")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("diagnosis/form"))
                .andExpect(model().attribute("diagnosisMode", "edit"))
                .andExpect(model().attribute("error", containsString("早于入院日期")));

        // 校验失败时不更新原记录
        Diagnosis unchanged = diagnosisService.getById("DG20261205003");
        assertNotNull(unchanged);
        assertEquals("胆囊结石伴慢性胆囊炎。", unchanged.getDiagnosisText());
    }

    @Test
    @Transactional
    @DisplayName("编辑不能通过请求参数更换患者或医生")
    void editCannotChangePatientOrDoctor() throws Exception {
        mockMvc.perform(editRequest("DG20261205003", "普外科",
                        "关联关系保护测试", "2026-12-06T10:00")
                        .param("admissionNo", "ZY20261203002")
                        .param("doctorNo", "D002")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/diagnoses/DG20261205003"));

        Diagnosis updated = diagnosisService.getById("DG20261205003");
        assertNotNull(updated);
        assertEquals("ZY20261205003", updated.getAdmissionNo());
        assertEquals("D001", updated.getDoctorNo());
    }

    @Test
    @Transactional
    @DisplayName("编辑不能通过请求参数修改诊断编号")
    void editCannotChangeDiagnosisNo() throws Exception {
        mockMvc.perform(editRequest("DG20261205003", "普外科",
                        "编号保护测试", "2026-12-06T10:00")
                        .param("newDiagnosisNo", "TDG-CHANGED")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/diagnoses/DG20261205003"));

        assertNotNull(diagnosisService.getById("DG20261205003"));
        assertNull(diagnosisService.getById("TDG-CHANGED"));
    }

    // ================= 删除权限与业务规则 =================

    @Test
    @Transactional
    @DisplayName("ADMIN 删除存在的诊断成功，且不级联删除患者和医生")
    void adminDeletesDiagnosis() throws Exception {
        mockMvc.perform(post("/diagnoses/manage/delete/DG20261205003")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/diagnoses"))
                .andExpect(flash().attribute("success", containsString("已删除")));

        assertNull(diagnosisService.getById("DG20261205003"));
        assertEquals(6L, diagnosisService.count());
        assertNotNull(patientService.getById("ZY20261205003"));
        assertNotNull(doctorService.getById("D001"));
    }

    @Test
    @DisplayName("ADMIN 删除不存在的诊断返回列表并提示")
    void adminDeleteMissingDiagnosis() throws Exception {
        mockMvc.perform(post("/diagnoses/manage/delete/DG-NOT-EXIST")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/diagnoses"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    @Test
    @DisplayName("DOCTOR 删除诊断请求返回 403")
    void doctorDeleteForbidden() throws Exception {
        mockMvc.perform(post("/diagnoses/manage/delete/DG20261205003")
                        .session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("NURSE 删除诊断请求返回 403")
    void nurseDeleteForbidden() throws Exception {
        mockMvc.perform(post("/diagnoses/manage/delete/DG20261205003")
                        .session(sessionOf("NURSE", "N001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("PATIENT 删除诊断请求返回 403")
    void patientDeleteForbidden() throws Exception {
        mockMvc.perform(post("/diagnoses/manage/delete/DG20261205003")
                        .session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("匿名删除诊断请求跳转登录页")
    void anonymousDeleteRedirected() throws Exception {
        mockMvc.perform(post("/diagnoses/manage/delete/DG20261205003"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("GET 请求不能触发诊断删除")
    void getDeleteNotAllowed() throws Exception {
        mockMvc.perform(get("/diagnoses/manage/delete/DG20261205003")
                        .session(sessionOf("ADMIN", null)))
                .andExpect(status().isMethodNotAllowed());

        assertNotNull(diagnosisService.getById("DG20261205003"));
    }

    @Test
    @DisplayName("ADMIN 列表显示删除入口和二次确认")
    void adminListShowsDeleteEntry() throws Exception {
        mockMvc.perform(get("/diagnoses").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("diagnosis-delete-form")))
                .andExpect(content().string(containsString("确认删除诊断记录")));
    }

    @Test
    @DisplayName("DOCTOR 列表不显示删除入口")
    void doctorListHidesDeleteEntry() throws Exception {
        mockMvc.perform(get("/diagnoses").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("diagnosis-delete-form"))))
                .andExpect(content().string(not(containsString("确认删除诊断记录"))));
    }

    @Test
    @DisplayName("ADMIN 详情显示删除入口和二次确认")
    void adminDetailShowsDeleteEntry() throws Exception {
        mockMvc.perform(get("/diagnoses/DG20261205003").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("diagnosis-delete-form")))
                .andExpect(content().string(containsString("删除诊断")))
                .andExpect(content().string(containsString("确认删除诊断记录")));
    }

    @Test
    @DisplayName("DOCTOR 详情不显示删除入口")
    void doctorDetailHidesDeleteEntry() throws Exception {
        mockMvc.perform(get("/diagnoses/DG20261205003").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("diagnosis-delete-form"))))
                .andExpect(content().string(not(containsString("删除诊断"))));
    }

    // ================= 测试辅助 =================

    private void assertCreateRejected(MockHttpServletRequestBuilder request,
                                      String errorFragment) throws Exception {
        mockMvc.perform(request.session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("diagnosis/form"))
                .andExpect(model().attribute("diagnosisMode", "create"))
                .andExpect(model().attribute("error", containsString(errorFragment)))
                .andExpect(content().string(containsString(errorFragment)));
    }

    private MockHttpServletRequestBuilder createRequest(String diagnosisNo, String admissionNo,
                                                        String doctorNo, String department,
                                                        String diagnosisText, String diagnosisDate) {
        return post("/diagnoses/manage/save")
                .param("diagnosisNo", diagnosisNo)
                .param("admissionNo", admissionNo)
                .param("doctorNo", doctorNo)
                .param("department", department)
                .param("diagnosisText", diagnosisText)
                .param("diagnosisDate", diagnosisDate);
    }

    private MockHttpServletRequestBuilder editRequest(String diagnosisNo, String department,
                                                      String diagnosisText, String diagnosisDate) {
        return post("/diagnoses/manage/edit")
                .param("diagnosisNo", diagnosisNo)
                .param("department", department)
                .param("diagnosisText", diagnosisText)
                .param("diagnosisDate", diagnosisDate);
    }

    private MockHttpSession sessionOf(String role, String businessId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY,
                new LoginUser(1L, "test-" + role.toLowerCase(), role, businessId));
        return session;
    }
}

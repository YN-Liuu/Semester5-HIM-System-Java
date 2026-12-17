package com.hospital.management;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Bed;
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
import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasSize;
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
 * 病床管理模块：角色授权、数据范围与 CRUD 行为验证。
 * 写操作测试在事务中执行并自动回滚，临时数据统一使用 TBED / TZY 前缀。
 */
@SpringBootTest
@AutoConfigureMockMvc
class BedModuleTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BedService bedService;

    @Autowired
    private PatientService patientService;

    // ================= 角色与数据范围 =================

    @Test
    @DisplayName("未登录访问病床列表跳转登录页")
    void anonymousRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/beds"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("ADMIN 可查看全部 8 张病床")
    void adminSeesAllBeds() throws Exception {
        mockMvc.perform(get("/beds").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("bed/list"))
                .andExpect(model().attribute("beds", hasSize(8)))
                .andExpect(model().attribute("canManage", true));
    }

    @Test
    @DisplayName("DOCTOR 可查看全部病床但没有管理按钮")
    void doctorSeesAllBedsReadOnly() throws Exception {
        mockMvc.perform(get("/beds").session(sessionOf("DOCTOR", "D001")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("beds", hasSize(8)))
                .andExpect(model().attribute("canManage", false))
                .andExpect(content().string(not(containsString("新增病床"))));
    }

    @Test
    @DisplayName("NURSE 仅能看到本人负责的 4 张病床")
    void nurseSeesOnlyOwnBeds() throws Exception {
        mockMvc.perform(get("/beds").session(sessionOf("NURSE", "N004")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("beds", hasSize(4)))
                .andExpect(model().attribute("canManage", false))
                .andExpect(content().string(containsString("301-2")))
                .andExpect(content().string(not(containsString("301-3"))));
    }

    @Test
    @DisplayName("NURSE 请求病床写接口全部 403")
    void nurseCannotManage() throws Exception {
        assertManageForbidden("NURSE", "N004");
    }

    @Test
    @DisplayName("PATIENT 访问病床列表返回 403")
    void patientForbidden() throws Exception {
        mockMvc.perform(get("/beds").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("ADMIN 可访问新增与编辑表单")
    void adminCanOpenForms() throws Exception {
        mockMvc.perform(get("/beds/manage/new").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("bed/form"));

        mockMvc.perform(get("/beds/manage/edit/302-2").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("bed/form"));
    }

    // ================= 新增 =================

    @Test
    @Transactional
    @DisplayName("新增病床成功且 is_vacant 使用数据库默认值 1")
    void createUsesDefaultVacant() throws Exception {
        mockMvc.perform(post("/beds/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("bedId", "TBED001")
                        .param("wardNo", "T-WARD1")
                        .param("bedNo", "1")
                        .param("type", "测试床"))
                .andExpect(redirectedUrl("/beds"))
                .andExpect(flash().attribute("success", containsString("新增成功")));

        Bed saved = bedService.getById("TBED001");
        assertNotNull(saved);
        assertEquals(Boolean.TRUE, saved.getIsVacant(), "新增病床应为空闲");
        assertEquals("测试床", saved.getType());
    }

    @Test
    @Transactional
    @DisplayName("病床编号重复给出友好提示")
    void duplicateBedIdRejected() throws Exception {
        mockMvc.perform(post("/beds/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("bedId", "301-1")
                        .param("wardNo", "999").param("bedNo", "9"))
                .andExpect(redirectedUrl("/beds/manage/new"))
                .andExpect(flash().attribute("error", containsString("已存在")));
    }

    @Test
    @Transactional
    @DisplayName("病房号与床位号组合重复给出友好提示")
    void duplicateWardBedRejected() throws Exception {
        mockMvc.perform(post("/beds/manage/save")
                        .session(sessionOf("ADMIN", null))
                        .param("bedId", "TBED002")
                        .param("wardNo", "301").param("bedNo", "1"))
                .andExpect(redirectedUrl("/beds/manage/new"))
                .andExpect(flash().attribute("error", containsString("已存在床位号")));
        assertNull(bedService.getById("TBED002"));
    }

    @Test
    @Transactional
    @DisplayName("必填与长度校验")
    void requiredAndLengthValidation() throws Exception {
        mockMvc.perform(post("/beds/manage/save").session(sessionOf("ADMIN", null))
                        .param("bedId", "").param("wardNo", "W").param("bedNo", "1"))
                .andExpect(flash().attribute("error", containsString("病床编号不能为空")));

        mockMvc.perform(post("/beds/manage/save").session(sessionOf("ADMIN", null))
                        .param("bedId", "T".repeat(21)).param("wardNo", "W").param("bedNo", "1"))
                .andExpect(flash().attribute("error", containsString("病床编号长度不能超过 20")));

        mockMvc.perform(post("/beds/manage/save").session(sessionOf("ADMIN", null))
                        .param("bedId", "TBED003").param("wardNo", "W".repeat(21)).param("bedNo", "1"))
                .andExpect(flash().attribute("error", containsString("病房号长度不能超过 20")));

        mockMvc.perform(post("/beds/manage/save").session(sessionOf("ADMIN", null))
                        .param("bedId", "TBED003").param("wardNo", "W").param("bedNo", "1".repeat(11)))
                .andExpect(flash().attribute("error", containsString("床位号长度不能超过 10")));

        assertNull(bedService.getById("TBED003"));
    }

    @Test
    @Transactional
    @DisplayName("负责护士可为空，也可绑定真实护士")
    void nurseOptionalAndBindable() throws Exception {
        mockMvc.perform(post("/beds/manage/save").session(sessionOf("ADMIN", null))
                        .param("bedId", "TBED004").param("wardNo", "T-WARD1").param("bedNo", "4")
                        .param("nurseNo", ""))
                .andExpect(redirectedUrl("/beds"));
        assertNull(bedService.getById("TBED004").getNurseNo(), "空护士编号应存为 NULL");

        mockMvc.perform(post("/beds/manage/save").session(sessionOf("ADMIN", null))
                        .param("bedId", "TBED005").param("wardNo", "T-WARD1").param("bedNo", "5")
                        .param("nurseNo", "N001"))
                .andExpect(redirectedUrl("/beds"));
        assertEquals("N001", bedService.getById("TBED005").getNurseNo());
    }

    @Test
    @Transactional
    @DisplayName("不存在的护士编号被拒绝")
    void nonexistentNurseRejected() throws Exception {
        mockMvc.perform(post("/beds/manage/save").session(sessionOf("ADMIN", null))
                        .param("bedId", "TBED006").param("wardNo", "T-WARD1").param("bedNo", "6")
                        .param("nurseNo", "N-NOT-EXIST"))
                .andExpect(flash().attribute("error", containsString("不存在")));
        assertNull(bedService.getById("TBED006"));
    }

    // ================= 编辑 =================

    @Test
    @Transactional
    @DisplayName("编辑类型并清空负责护士")
    void editTypeAndClearNurse() throws Exception {
        Bed bed = createBed("TBED010", "T-WARD2", "1", "旧类型", "N001");

        mockMvc.perform(post("/beds/manage/edit").session(sessionOf("ADMIN", null))
                        .param("bedId", bed.getBedId())
                        .param("wardNo", bed.getWardNo())
                        .param("bedNo", bed.getBedNo())
                        .param("type", "")
                        .param("nurseNo", ""))
                .andExpect(redirectedUrl("/beds"))
                .andExpect(flash().attribute("success", containsString("修改成功")));

        Bed updated = bedService.getById("TBED010");
        assertNull(updated.getType(), "类型应被清空为 NULL");
        assertNull(updated.getNurseNo(), "护士应被清空为 NULL");
    }

    @Test
    @Transactional
    @DisplayName("有在院患者时禁止修改病房号和床位号")
    void wardLockedWhenPatientInHospital() throws Exception {
        mockMvc.perform(post("/beds/manage/edit").session(sessionOf("ADMIN", null))
                        .param("bedId", "301-1")
                        .param("wardNo", "999")
                        .param("bedNo", "9")
                        .param("type", "普通床"))
                .andExpect(redirectedUrl("/beds/manage/edit/301-1"))
                .andExpect(flash().attribute("error", containsString("无法修改病房号或床位号")));

        Bed bed = bedService.getById("301-1");
        assertEquals("301", bed.getWardNo(), "病房号不应被修改");
        assertEquals("1", bed.getBedNo(), "床位号不应被修改");
    }

    @Test
    @Transactional
    @DisplayName("无在院患者时允许修改病房号和床位号")
    void wardEditableWithoutInHospitalPatient() throws Exception {
        Bed bed = createBed("TBED011", "T-WARD3", "1", null, null);

        mockMvc.perform(post("/beds/manage/edit").session(sessionOf("ADMIN", null))
                        .param("bedId", bed.getBedId())
                        .param("wardNo", "T-WARD4")
                        .param("bedNo", "9")
                        .param("type", "普通床"))
                .andExpect(redirectedUrl("/beds"));

        Bed updated = bedService.getById("TBED011");
        assertEquals("T-WARD4", updated.getWardNo());
        assertEquals("9", updated.getBedNo());
    }

    @Test
    @Transactional
    @DisplayName("编辑不修改 is_vacant")
    void editDoesNotTouchVacant() throws Exception {
        Bed bed = createBed("TBED012", "T-WARD5", "1", null, null);
        bedService.update(Wrappers.<Bed>lambdaUpdate()
                .eq(Bed::getBedId, "TBED012").set(Bed::getIsVacant, false));
        assertFalse(bedService.getById("TBED012").getIsVacant(), "前置条件：置为占用");

        mockMvc.perform(post("/beds/manage/edit").session(sessionOf("ADMIN", null))
                        .param("bedId", bed.getBedId())
                        .param("wardNo", bed.getWardNo())
                        .param("bedNo", bed.getBedNo())
                        .param("type", "改类型"))
                .andExpect(redirectedUrl("/beds"));

        assertFalse(bedService.getById("TBED012").getIsVacant(), "is_vacant 不应被编辑操作改变");
        assertEquals("改类型", bedService.getById("TBED012").getType());
    }

    @Test
    @Transactional
    @DisplayName("编辑后 updated_at 由数据库自动更新")
    void updatedAtMaintainedByDatabase() throws Exception {
        Bed bed = createBed("TBED013", "T-WARD6", "1", null, null);
        LocalDateTime baseline = LocalDateTime.of(2020, 1, 1, 0, 0, 0);
        bedService.update(Wrappers.<Bed>lambdaUpdate()
                .eq(Bed::getBedId, bed.getBedId()).set(Bed::getUpdatedAt, baseline));

        mockMvc.perform(post("/beds/manage/edit").session(sessionOf("ADMIN", null))
                        .param("bedId", bed.getBedId())
                        .param("wardNo", bed.getWardNo())
                        .param("bedNo", bed.getBedNo())
                        .param("type", "新类型"))
                .andExpect(redirectedUrl("/beds"));

        assertTrue(bedService.getById("TBED013").getUpdatedAt().isAfter(baseline),
                "updated_at 应由数据库刷新");
    }

    // ================= 删除 =================

    @Test
    @Transactional
    @DisplayName("删除有在院患者的病床被阻止")
    void deleteBlockedByInHospitalPatient() throws Exception {
        mockMvc.perform(post("/beds/manage/delete/301-1").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/beds"))
                .andExpect(flash().attribute("error", containsString("当前有在院患者")));

        assertNotNull(bedService.getById("301-1"));
    }

    @Test
    @Transactional
    @DisplayName("删除仅有历史住院记录的病床被阻止并提示条数")
    void deleteBlockedByHistoryPatient() throws Exception {
        mockMvc.perform(post("/beds/manage/delete/301-2").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/beds"))
                .andExpect(flash().attribute("error", containsString("历史住院记录")));

        assertNotNull(bedService.getById("301-2"));
    }

    @Test
    @Transactional
    @DisplayName("删除无患者引用的临时病床成功")
    void deleteUnreferencedBed() throws Exception {
        createBed("TBED020", "T-WARD7", "1", null, null);

        mockMvc.perform(post("/beds/manage/delete/TBED020").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/beds"))
                .andExpect(flash().attribute("success", containsString("已删除")));

        assertNull(bedService.getById("TBED020"));
    }

    @Test
    @Transactional
    @DisplayName("删除不存在的病床给出友好提示")
    void deleteMissingBed() throws Exception {
        mockMvc.perform(post("/beds/manage/delete/NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(redirectedUrl("/beds"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    // ================= 在院患者与历史记录 =================

    @Test
    @Transactional
    @DisplayName("历史住院记录不会让空床显示为被占用")
    void historyRecordDoesNotOccupyBed() throws Exception {
        Bed bed = createBed("TBED030", "T-WARD8", "1", null, null);
        createPatient("TZY030", bed, LocalDate.now().minusDays(20), LocalDate.now().minusDays(10));

        mockMvc.perform(get("/beds").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("TBED030")));
        assertTrue(bedService.getById("TBED030").getIsVacant(), "仅有历史记录的病床应保持空闲");
    }

    @Test
    @Transactional
    @DisplayName("一床多条未出院记录时页面显示数据异常")
    void multipleInHospitalPatientsShownAsAnomaly() throws Exception {
        Bed bed = createBed("TBED031", "T-WARD9", "1", null, null);
        createPatient("TZY031", bed, LocalDate.now(), null);
        createPatient("TZY032", bed, LocalDate.now(), null);

        mockMvc.perform(get("/beds").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("数据异常：2 名在院患者")));
    }

    @Test
    @Transactional
    @DisplayName("在院患者显示在对应病床行")
    void inHospitalPatientShownInRow() throws Exception {
        Bed bed = createBed("TBED032", "T-WARD10", "1", null, null);
        createPatient("TZY033", bed, LocalDate.now(), null);

        mockMvc.perform(get("/beds").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("住院测试患者")));
    }

    // ================= 工具方法 =================

    private Bed createBed(String bedId, String wardNo, String bedNo, String type, String nurseNo) {
        Bed bed = new Bed();
        bed.setBedId(bedId);
        bed.setWardNo(wardNo);
        bed.setBedNo(bedNo);
        bed.setType(type);
        bed.setNurseNo(nurseNo);
        bedService.save(bed);
        return bed;
    }

    private void createPatient(String admissionNo, Bed bed, LocalDate admissionDate, LocalDate dischargeDate) {
        Patient patient = new Patient();
        patient.setAdmissionNo(admissionNo);
        patient.setName("住院测试患者");
        patient.setGender("M");
        patient.setWardNo(bed.getWardNo());
        patient.setBedId(bed.getBedId());
        patient.setAdmissionDate(admissionDate);
        patient.setDischargeDate(dischargeDate);
        patientService.save(patient);
    }

    private void assertManageForbidden(String role, String businessId) throws Exception {
        MockHttpSession session = sessionOf(role, businessId);

        mockMvc.perform(get("/beds/manage/new").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(get("/beds/manage/edit/301-1").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/beds/manage/save").session(session)
                        .param("bedId", "HACKB1").param("wardNo", "W").param("bedNo", "1"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/beds/manage/edit").session(session)
                        .param("bedId", "301-1").param("wardNo", "301").param("bedNo", "1"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));

        mockMvc.perform(post("/beds/manage/delete/301-1").session(session))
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

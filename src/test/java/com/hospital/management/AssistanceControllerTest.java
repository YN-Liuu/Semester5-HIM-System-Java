package com.hospital.management;

import com.hospital.management.controller.AssistanceController;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Assistance;
import com.hospital.management.interceptor.LoginInterceptor;
import com.hospital.management.interceptor.RoleInterceptor;
import com.hospital.management.service.AssistanceService;
import com.hospital.management.service.DoctorService;
import com.hospital.management.service.NurseService;
import com.hospital.management.service.SurgeryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.FlashMap;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoMoreInteractions;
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
 * 手术协助管理 Controller 测试。
 * 使用 standalone MockMvc + Spring 上下文自动装配的 ThymeleafViewResolver，
 * 让列表与表单页面通过真实 Thymeleaf 模板渲染；
 * 拦截器使用生产代码中的真实 LoginInterceptor 与 RoleInterceptor，
 * 权限断言验证的是真实规则匹配结果，而不是手工复写的角色判断。
 */
@SpringBootTest
class AssistanceControllerTest {

    /** 主刀医生为 D003 的手术，已存在 A0001(D004)、A0002(N001)、A0003(N003) */
    private static final String SURGERY_A = "S20261202001";

    /** 主刀医生为 D002 的手术，已存在 A0004(D004)、A0005(N002) */
    private static final String SURGERY_B = "S20261204002";

    @Autowired
    private AssistanceService assistanceService;

    @Autowired
    private SurgeryService surgeryService;

    @Autowired
    private DoctorService doctorService;

    @Autowired
    private NurseService nurseService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = buildMockMvc(assistanceService);
    }

    // ================= 列表数据范围 =================

    @Test
    @DisplayName("ADMIN 能查询全部协助记录")
    void adminSeesAllAssistances() throws Exception {
        mockMvc.perform(get("/assistances").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("assistance/list"))
                .andExpect(model().attribute("assistances", hasSize(12)))
                .andExpect(model().attribute("canManage", true))
                .andExpect(model().attribute("surgeryLabels", org.hamcrest.Matchers.aMapWithSize(5)))
                .andExpect(model().attribute("doctorLabels", org.hamcrest.Matchers.aMapWithSize(6)))
                .andExpect(model().attribute("nurseLabels", org.hamcrest.Matchers.aMapWithSize(6)))
                .andExpect(content().string(containsString("手术协助管理")))
                .andExpect(content().string(containsString("新增协助")))
                .andExpect(content().string(containsString("A0001")))
                .andExpect(content().string(containsString("阑尾切除术")));
    }

    @Test
    @DisplayName("DOCTOR 只能看到本人作为协助医生的记录")
    void doctorSeesOwnAssistances() throws Exception {
        List<String> numbers = assistanceNumbersFor("DOCTOR", "D004", null, null);
        assertEquals(List.of("A0001", "A0004"), numbers);
        mockMvc.perform(get("/assistances").session(sessionOf("DOCTOR", "D004")))
                .andExpect(model().attribute("canManage", false))
                .andExpect(content().string(not(containsString("新增协助"))))
                .andExpect(content().string(not(containsString("/assistances/manage/edit"))));
    }

    @Test
    @DisplayName("NURSE 只能看到本人作为协助护士的记录")
    void nurseSeesOwnAssistances() throws Exception {
        // 按手术编号升序、协助编号升序：S20261126005(A0012)、S20261202001(A0002)、S20261206003(A0008)
        assertEquals(List.of("A0012", "A0002", "A0008"), assistanceNumbersFor("NURSE", "N001", null, null));
    }

    @Test
    @DisplayName("DOCTOR 通过 surgeryNo 筛选不会看到其他医生的记录")
    void doctorSurgeryNoFilterCannotWidenScope() throws Exception {
        assertEquals(List.of("A0001"), assistanceNumbersFor("DOCTOR", "D004", SURGERY_A, null));
        // D004 没有参与该手术，即便该手术存在协助记录也必须为空
        assertEquals(List.of(), assistanceNumbersFor("DOCTOR", "D004", "S20261206003", null));
    }

    @Test
    @DisplayName("NURSE 通过 surgeryNo 筛选不会看到其他护士的记录")
    void nurseSurgeryNoFilterCannotWidenScope() throws Exception {
        assertEquals(List.of("A0008"), assistanceNumbersFor("NURSE", "N001", "S20261206003", null));
        assertEquals(List.of("A0002"), assistanceNumbersFor("NURSE", "N001", SURGERY_A, null));
    }

    @Test
    @DisplayName("assistantType 筛选不会扩大数据范围")
    void assistantTypeFilterKeepsScope() throws Exception {
        assertEquals(List.of(), assistanceNumbersFor("DOCTOR", "D004", null, "nurse"));
        assertEquals(List.of(), assistanceNumbersFor("NURSE", "N001", null, "doctor"));
        assertEquals(5, assistanceNumbersFor("ADMIN", null, null, "doctor").size());
        assertEquals(7, assistanceNumbersFor("ADMIN", null, null, "nurse").size());
        assertEquals(12, assistanceNumbersFor("ADMIN", null, null, "INVALID").size(), "非法类型不参与筛选");
    }

    @Test
    @DisplayName("PATIENT 访问协助列表返回 403")
    void patientForbiddenOnList() throws Exception {
        mockMvc.perform(get("/assistances").session(sessionOf("PATIENT", "ZY20261201001")))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/403"));
    }

    @Test
    @DisplayName("匿名访问协助列表跳转登录页")
    void anonymousRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/assistances"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    // ================= 写操作权限 =================

    @Test
    @DisplayName("ADMIN 可以访问新增表单并拿到完整下拉数据")
    void adminCanOpenCreateForm() throws Exception {
        mockMvc.perform(get("/assistances/manage/new").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("assistance/form"))
                .andExpect(model().attribute("formMode", "create"))
                .andExpect(model().attribute("surgeries", hasSize(5)))
                .andExpect(model().attribute("doctors", hasSize(6)))
                .andExpect(model().attribute("nurses", hasSize(6)))
                .andExpect(model().attribute("doctorRoles", List.of("第一助手", "第二助手")))
                .andExpect(model().attribute("nurseRoles", List.of("器械护士", "巡回护士")))
                .andExpect(content().string(containsString("新增手术协助")))
                .andExpect(content().string(containsString("name=\"assistanceNo\"")))
                .andExpect(content().string(containsString("name=\"surgeryNo\"")))
                .andExpect(content().string(containsString("name=\"assistantType\"")))
                .andExpect(content().string(containsString("name=\"assistantNo\"")))
                .andExpect(content().string(containsString("name=\"role\"")))
                .andExpect(content().string(containsString("/assistances/manage/save")));
    }

    @Test
    @DisplayName("ADMIN 可以访问编辑表单，且只提供对应人员类型的角色")
    void adminCanOpenEditForm() throws Exception {
        mockMvc.perform(get("/assistances/manage/edit/A0002").session(sessionOf("ADMIN", null)))
                .andExpect(status().isOk())
                .andExpect(view().name("assistance/form"))
                .andExpect(model().attribute("formMode", "edit"))
                .andExpect(model().attribute("assistantType", "nurse"))
                .andExpect(model().attribute("roleOptions", List.of("器械护士", "巡回护士")))
                .andExpect(model().attribute("assistantLabel", "周秀兰（N001）"))
                .andExpect(content().string(containsString("编辑手术协助")))
                .andExpect(content().string(containsString("周秀兰（N001）")))
                .andExpect(content().string(containsString("/assistances/manage/edit")))
                // 编辑表单不得出现可修改手术、人员类型或协助人员的可编辑控件
                .andExpect(content().string(not(containsString("name=\"surgeryNo\""))))
                .andExpect(content().string(not(containsString("name=\"assistantType\""))))
                .andExpect(content().string(not(containsString("name=\"assistantNo\""))))
                .andExpect(content().string(not(containsString("name=\"doctorNo\""))))
                .andExpect(content().string(not(containsString("name=\"nurseNo\""))));
    }

    @Test
    @DisplayName("ADMIN 可以提交新增")
    @Transactional
    void adminCanCreateAssistance() throws Exception {
        mockMvc.perform(post("/assistances/manage/save").session(sessionOf("ADMIN", null))
                        .param("assistanceNo", "TAS201")
                        .param("surgeryNo", SURGERY_A)
                        .param("assistantType", "doctor")
                        .param("assistantNo", "D005")
                        .param("role", "第二助手"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assistances"))
                .andExpect(flash().attribute("success", containsString("TAS201 新增成功")));

        Assistance created = assistanceService.getById("TAS201");
        assertNotNull(created, "协助记录应写入数据库");
        assertEquals(SURGERY_A, created.getSurgeryNo());
        assertEquals("D005", created.getDoctorNo());
        assertNull(created.getNurseNo());
        assertEquals("第二助手", created.getRole());
    }

    @Test
    @DisplayName("ADMIN 可以提交编辑并只修改角色")
    @Transactional
    void adminCanUpdateRole() throws Exception {
        mockMvc.perform(post("/assistances/manage/edit").session(sessionOf("ADMIN", null))
                        .param("assistanceNo", "A0001")
                        .param("role", "第二助手"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assistances"))
                .andExpect(flash().attribute("success", containsString("修改成功")));

        Assistance updated = assistanceService.getById("A0001");
        assertEquals("第二助手", updated.getRole());
        assertEquals(SURGERY_A, updated.getSurgeryNo());
        assertEquals("D004", updated.getDoctorNo());
    }

    @Test
    @DisplayName("ADMIN 可以删除协助记录")
    @Transactional
    void adminCanDeleteAssistance() throws Exception {
        mockMvc.perform(post("/assistances/manage/delete/A0003").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assistances"))
                .andExpect(flash().attribute("success", containsString("已删除")));

        assertNull(assistanceService.getById("A0003"), "协助记录应被删除");
        assertNotNull(surgeryService.getById(SURGERY_A), "不得级联删除手术");
        assertNotNull(doctorService.getById("D004"), "不得级联删除医生");
        assertNotNull(nurseService.getById("N003"), "不得级联删除护士");
    }

    @Test
    @DisplayName("DOCTOR 访问新增、编辑、删除路由全部 403")
    void doctorForbiddenOnManageRoutes() throws Exception {
        assertManageForbidden("DOCTOR", "D004");
    }

    @Test
    @DisplayName("NURSE 访问新增、编辑、删除路由全部 403")
    void nurseForbiddenOnManageRoutes() throws Exception {
        assertManageForbidden("NURSE", "N001");
    }

    @Test
    @DisplayName("PATIENT 访问全部协助路由均 403")
    void patientForbiddenOnAllRoutes() throws Exception {
        MockHttpSession session = sessionOf("PATIENT", "ZY20261201001");
        mockMvc.perform(get("/assistances/manage/new").session(session))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
        mockMvc.perform(get("/assistances/manage/edit/A0001").session(session))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
        mockMvc.perform(post("/assistances/manage/save").session(session)
                        .param("assistanceNo", "TPA001").param("surgeryNo", SURGERY_A)
                        .param("assistantType", "doctor").param("assistantNo", "D001")
                        .param("role", "第一助手"))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
        mockMvc.perform(post("/assistances/manage/edit").session(session)
                        .param("assistanceNo", "A0001").param("role", "第二助手"))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
        mockMvc.perform(post("/assistances/manage/delete/A0001").session(session))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));

        assertNull(assistanceService.getById("TPA001"), "越权新增不应生效");
        assertEquals("第一助手", assistanceService.getById("A0001").getRole(), "越权编辑不应生效");
        assertNotNull(assistanceService.getById("A0001"), "越权删除不应生效");
    }

    // ================= 新增：映射与异常处理 =================

    @Test
    @DisplayName("新增医生协助时只映射 doctorNo")
    @Transactional
    void createDoctorMapsDoctorNoOnly() throws Exception {
        mockMvc.perform(post("/assistances/manage/save").session(sessionOf("ADMIN", null))
                        .param("assistanceNo", "TAS202")
                        .param("surgeryNo", SURGERY_B)
                        .param("assistantType", "doctor")
                        .param("assistantNo", "D005")
                        .param("role", "第一助手"))
                .andExpect(status().is3xxRedirection());

        Assistance created = assistanceService.getById("TAS202");
        assertEquals("D005", created.getDoctorNo());
        assertNull(created.getNurseNo(), "医生协助不得同时写入护士编号");
    }

    @Test
    @DisplayName("新增护士协助时只映射 nurseNo")
    @Transactional
    void createNurseMapsNurseNoOnly() throws Exception {
        mockMvc.perform(post("/assistances/manage/save").session(sessionOf("ADMIN", null))
                        .param("assistanceNo", "TAS203")
                        .param("surgeryNo", SURGERY_B)
                        .param("assistantType", "nurse")
                        .param("assistantNo", "N005")
                        .param("role", "巡回护士"))
                .andExpect(status().is3xxRedirection());

        Assistance created = assistanceService.getById("TAS203");
        assertEquals("N005", created.getNurseNo());
        assertNull(created.getDoctorNo(), "护士协助不得同时写入医生编号");
    }

    @Test
    @DisplayName("非法 assistantType 被拒绝并保留表单输入")
    void invalidAssistantTypeRejected() throws Exception {
        mockMvc.perform(post("/assistances/manage/save").session(sessionOf("ADMIN", null))
                        .param("assistanceNo", "TAS204")
                        .param("surgeryNo", SURGERY_B)
                        .param("assistantType", "patient")
                        .param("assistantNo", "D005")
                        .param("role", "第一助手"))
                .andExpect(status().isOk())
                .andExpect(view().name("assistance/form"))
                .andExpect(model().attribute("error", containsString("只能是医生（doctor）或护士（nurse）")))
                .andExpect(model().attribute("assistantNoValue", "D005"));

        assertNull(assistanceService.getById("TAS204"));
    }

    @Test
    @DisplayName("Service 业务校验异常转成表单友好提示")
    void serviceValidationErrorShown() throws Exception {
        // D003 是 SURGERY_A 的主刀医生，不得兼任协助医生
        mockMvc.perform(post("/assistances/manage/save").session(sessionOf("ADMIN", null))
                        .param("assistanceNo", "TAS205")
                        .param("surgeryNo", SURGERY_A)
                        .param("assistantType", "doctor")
                        .param("assistantNo", "D003")
                        .param("role", "第一助手"))
                .andExpect(status().isOk())
                .andExpect(view().name("assistance/form"))
                .andExpect(model().attribute("error", containsString("主刀医生")));

        assertNull(assistanceService.getById("TAS205"));
    }

    @Test
    @DisplayName("DuplicateKeyException 转成重复添加提示")
    void duplicateKeyShowsFriendlyMessage() throws Exception {
        AssistanceService mocked = mock(AssistanceService.class);
        when(mocked.createAssistance(any(), any(), any(), any(), any()))
                .thenThrow(new DuplicateKeyException("uk_assistance_surgery_doctor"));

        buildMockMvc(mocked).perform(post("/assistances/manage/save").session(sessionOf("ADMIN", null))
                        .param("assistanceNo", "TAS206")
                        .param("surgeryNo", SURGERY_A)
                        .param("assistantType", "doctor")
                        .param("assistantNo", "D005")
                        .param("role", "第一助手"))
                .andExpect(status().isOk())
                .andExpect(view().name("assistance/form"))
                .andExpect(model().attribute("error", containsString("已存在")));
    }

    @Test
    @DisplayName("DataIntegrityViolationException 转成约束提示且不提示成功")
    void dataIntegrityShowsFriendlyMessage() throws Exception {
        AssistanceService mocked = mock(AssistanceService.class);
        when(mocked.createAssistance(any(), any(), any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("chk_assistance_assistant_identity"));

        buildMockMvc(mocked).perform(post("/assistances/manage/save").session(sessionOf("ADMIN", null))
                        .param("assistanceNo", "TAS207")
                        .param("surgeryNo", SURGERY_A)
                        .param("assistantType", "doctor")
                        .param("assistantNo", "D005")
                        .param("role", "第一助手"))
                .andExpect(status().isOk())
                .andExpect(view().name("assistance/form"))
                .andExpect(model().attribute("error", containsString("数据不满足约束")));
    }

    // ================= 编辑与删除：参数与异常 =================

    @Test
    @DisplayName("编辑提交只把 assistanceNo 与 role 传给 Service")
    void updatePassesOnlyAssistanceNoAndRole() throws Exception {
        AssistanceService mocked = mock(AssistanceService.class);

        buildMockMvc(mocked).perform(post("/assistances/manage/edit").session(sessionOf("ADMIN", null))
                        .param("assistanceNo", "A0001")
                        .param("role", "第二助手")
                        .param("surgeryNo", SURGERY_B)
                        .param("doctorNo", "D001")
                        .param("nurseNo", "N004")
                        .param("assistantType", "nurse"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assistances"));

        verify(mocked).updateAssistanceRole("A0001", "第二助手");
        verifyNoMoreInteractions(mocked);
    }

    @Test
    @DisplayName("编辑不存在的记录给出友好提示")
    void editMissingRecordShowsMessage() throws Exception {
        mockMvc.perform(get("/assistances/manage/edit/A-NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assistances"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    @Test
    @DisplayName("编辑提交业务异常时提示失败")
    void updateValidationErrorShown() throws Exception {
        // A0002 是护士协助，不允许改成医生角色
        mockMvc.perform(post("/assistances/manage/edit").session(sessionOf("ADMIN", null))
                        .param("assistanceNo", "A0002")
                        .param("role", "第一助手"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assistances/manage/edit/A0002"))
                .andExpect(flash().attribute("error", containsString("器械护士或巡回护士")));

        assertEquals("器械护士", assistanceService.getById("A0002").getRole(), "角色应保持原值");
    }

    @Test
    @DisplayName("删除不存在的记录给出友好提示")
    void deleteMissingRecordShowsMessage() throws Exception {
        mockMvc.perform(post("/assistances/manage/delete/A-NOT-EXIST").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assistances"))
                .andExpect(flash().attribute("error", containsString("不存在")));
    }

    @Test
    @DisplayName("删除失败时不提示成功")
    void deleteFailureDoesNotShowSuccess() throws Exception {
        AssistanceService mocked = mock(AssistanceService.class);
        Assistance existing = new Assistance();
        existing.setAssistanceNo("A0001");
        when(mocked.getById("A0001")).thenReturn(existing);
        doThrow(new DataIntegrityViolationException("fk_assistance_surgery"))
                .when(mocked).removeById("A0001");

        MvcResult result = buildMockMvc(mocked)
                .perform(post("/assistances/manage/delete/A0001").session(sessionOf("ADMIN", null)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assistances"))
                .andExpect(flash().attribute("error", containsString("无法删除")))
                .andReturn();

        FlashMap flashMap = result.getFlashMap();
        assertNotNull(flashMap, "删除失败应写入 flash 属性");
        assertFalse(flashMap.containsKey("success"), "删除失败时不得出现成功提示");
    }

    // ================= 工具方法 =================

    /**
     * 使用真实 Controller 与真实拦截器构建 standalone MockMvc。
     * 视图解析器使用新建的 ThymeleafViewResolver（ClassLoaderTemplateResolver + LayoutDialect），
     * 指向 classpath:/templates/ 下的真实 Thymeleaf 模板，确保列表与表单页面真实渲染，
     * 而非仅解析视图名；新建的模板引擎未绑定 Spring 上下文，可安全用于 standalone setup。
     */
    private MockMvc buildMockMvc(AssistanceService assistanceServiceBean) {
        AssistanceController controller = new AssistanceController(
                assistanceServiceBean, surgeryService, doctorService, nurseService);
        return MockMvcBuilders.standaloneSetup(controller)
                .addInterceptors(new LoginInterceptor(), new RoleInterceptor())
                .setViewResolvers(buildThymeleafViewResolver())
                .build();
    }

    /**
     * 构建指向真实项目模板的 Thymeleaf 视图解析器。
     * 模板路径、后缀、模式与 application.yml 中 spring.thymeleaf 配置保持一致。
     */
    private ThymeleafViewResolver buildThymeleafViewResolver() {
        ClassLoaderTemplateResolver templateResolver = new ClassLoaderTemplateResolver();
        templateResolver.setPrefix("templates/");
        templateResolver.setSuffix(".html");
        templateResolver.setTemplateMode(TemplateMode.HTML);
        templateResolver.setCharacterEncoding("UTF-8");
        templateResolver.setCacheable(false);

        SpringTemplateEngine templateEngine = new SpringTemplateEngine();
        templateEngine.setTemplateResolver(templateResolver);
        templateEngine.addDialect(new LayoutDialect());

        ThymeleafViewResolver viewResolver = new ThymeleafViewResolver();
        viewResolver.setTemplateEngine(templateEngine);
        viewResolver.setCharacterEncoding("UTF-8");
        viewResolver.setOrder(1);
        return viewResolver;
    }

    private void assertManageForbidden(String role, String businessId) throws Exception {
        MockHttpSession session = sessionOf(role, businessId);

        mockMvc.perform(get("/assistances/manage/new").session(session))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
        mockMvc.perform(get("/assistances/manage/edit/A0001").session(session))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
        mockMvc.perform(post("/assistances/manage/save").session(session)
                        .param("assistanceNo", "TAS301").param("surgeryNo", SURGERY_A)
                        .param("assistantType", "doctor").param("assistantNo", "D005")
                        .param("role", "第一助手"))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
        mockMvc.perform(post("/assistances/manage/edit").session(session)
                        .param("assistanceNo", "A0001").param("role", "第二助手"))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));
        mockMvc.perform(post("/assistances/manage/delete/A0001").session(session))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/403"));

        assertNotNull(assistanceService.getById("A0001"), "越权删除不应生效");
        assertEquals("第一助手", assistanceService.getById("A0001").getRole(), "越权编辑不应生效");
        assertNull(assistanceService.getById("TAS301"), "越权新增不应生效");
    }

    @SuppressWarnings("unchecked")
    private List<String> assistanceNumbersFor(String role, String businessId,
                                              String surgeryNo, String assistantType) throws Exception {
        var request = get("/assistances").session(sessionOf(role, businessId));
        if (surgeryNo != null) {
            request.param("surgeryNo", surgeryNo);
        }
        if (assistantType != null) {
            request.param("assistantType", assistantType);
        }
        Object attribute = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn().getModelAndView().getModel().get("assistances");
        return ((List<Assistance>) attribute).stream().map(Assistance::getAssistanceNo).toList();
    }

    private MockHttpSession sessionOf(String role, String businessId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY,
                new LoginUser(1L, role.toLowerCase() + "_tester", role, businessId));
        return session;
    }
}

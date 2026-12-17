package com.hospital.management.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Assistance;
import com.hospital.management.entity.Doctor;
import com.hospital.management.entity.Nurse;
import com.hospital.management.entity.Surgery;
import com.hospital.management.service.AssistanceService;
import com.hospital.management.service.DoctorService;
import com.hospital.management.service.NurseService;
import com.hospital.management.service.SurgeryService;
import com.hospital.management.util.SessionUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 手术协助管理。
 * 只读路径 /assistances/**：ADMIN、DOCTOR、NURSE，数据范围在本类内按角色收敛；
 * 写操作路径 /assistances/manage/**：仅 ADMIN，由 RoleInterceptor 强制。
 * 当前用户身份一律取自 Session，不接受请求参数传入的 doctorNo / nurseNo。
 * 本类不维护手术，删除协助记录也不会级联删除手术、医生或护士。
 */
@Controller
@RequestMapping("/assistances")
public class AssistanceController {

    private static final String ACTIVE_MENU = "assistances";

    private static final String TYPE_DOCTOR = "doctor";

    private static final String TYPE_NURSE = "nurse";

    private static final List<String> DOCTOR_ROLES = List.of("第一助手", "第二助手");

    private static final List<String> NURSE_ROLES = List.of("器械护士", "巡回护士");

    private final AssistanceService assistanceService;

    private final SurgeryService surgeryService;

    private final DoctorService doctorService;

    private final NurseService nurseService;

    public AssistanceController(AssistanceService assistanceService,
                                SurgeryService surgeryService,
                                DoctorService doctorService,
                                NurseService nurseService) {
        this.assistanceService = assistanceService;
        this.surgeryService = surgeryService;
        this.doctorService = doctorService;
        this.nurseService = nurseService;
    }

    /**
     * 协助记录列表。
     * ADMIN 看全部；DOCTOR 只看本人作为协助医生的记录；NURSE 只看本人作为协助护士的记录。
     * 筛选条件只能与角色数据范围做 AND 组合，不会扩大可见范围。
     */
    @GetMapping
    public String list(@RequestParam(name = "surgeryNo", required = false) String surgeryNo,
                       @RequestParam(name = "assistantType", required = false) String assistantType,
                       Model model, HttpServletRequest request) {
        LoginUser loginUser = SessionUtils.requireLoginUser(request);

        model.addAttribute("assistances", visibleAssistances(loginUser, surgeryNo, assistantType));
        model.addAttribute("canManage", SessionUtils.ROLE_ADMIN.equals(loginUser.getRole()));
        model.addAttribute("surgeryNoFilter", trimToEmpty(surgeryNo));
        model.addAttribute("assistantTypeFilter", normalizeAssistantType(assistantType));
        model.addAttribute("surgeryLabels", surgeryLabels());
        model.addAttribute("doctorLabels", doctorLabels());
        model.addAttribute("nurseLabels", nurseLabels());
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "assistance/list";
    }

    /**
     * 新增表单，仅 ADMIN。
     */
    @GetMapping("/manage/new")
    public String createForm(Model model) {
        addFormOptions(model);
        model.addAttribute("assistance", new Assistance());
        model.addAttribute("formMode", "create");
        model.addAttribute("assistantType", TYPE_DOCTOR);
        model.addAttribute("assistantNoValue", "");
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "assistance/form";
    }

    /**
     * 保存新增，仅 ADMIN。
     * 前端只提交人员类型与人员编号，由本方法转换为 doctorNo / nurseNo，二者不会同时赋值。
     */
    @PostMapping("/manage/save")
    public String save(@RequestParam(name = "assistanceNo", required = false) String assistanceNo,
                       @RequestParam(name = "surgeryNo", required = false) String surgeryNo,
                       @RequestParam(name = "assistantType", required = false) String assistantType,
                       @RequestParam(name = "assistantNo", required = false) String assistantNo,
                       @RequestParam(name = "role", required = false) String role,
                       Model model, RedirectAttributes redirectAttributes) {
        // 非法人员类型归一化为 null，在下方统一转成友好提示，避免异常逃逸成 500
        String normalizedType = normalizeAssistantType(assistantType);
        String normalizedAssistantNo = trimToEmpty(assistantNo);
        try {
            if (normalizedType == null) {
                throw new IllegalArgumentException("协助人员类型只能是医生（doctor）或护士（nurse）");
            }
            if (normalizedAssistantNo.isEmpty()) {
                throw new IllegalArgumentException(TYPE_DOCTOR.equals(normalizedType)
                        ? "协助医生编号不能为空" : "协助护士编号不能为空");
            }
            Assistance created = assistanceService.createAssistance(assistanceNo, surgeryNo,
                    TYPE_DOCTOR.equals(normalizedType) ? normalizedAssistantNo : null,
                    TYPE_NURSE.equals(normalizedType) ? normalizedAssistantNo : null,
                    role);
            redirectAttributes.addFlashAttribute("success",
                    "协助记录 " + created.getAssistanceNo() + " 新增成功");
            return "redirect:/assistances";
        } catch (DuplicateKeyException ex) {
            return backToCreateForm(model, assistanceNo, surgeryNo, normalizedType, normalizedAssistantNo, role,
                    "协助记录新增失败：协助编号 " + trimToEmpty(assistanceNo)
                            + " 已存在，或该人员已在本台手术的协助名单中");
        } catch (DataIntegrityViolationException ex) {
            return backToCreateForm(model, assistanceNo, surgeryNo, normalizedType, normalizedAssistantNo, role,
                    "协助记录新增失败：数据不满足约束，一条记录只能关联一名医生或一名护士，"
                            + "且同一手术不能重复添加同一人员");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return backToCreateForm(model, assistanceNo, surgeryNo, normalizedType, normalizedAssistantNo, role,
                    ex.getMessage());
        }
    }

    /**
     * 编辑表单，仅 ADMIN。只能修改角色。
     */
    @GetMapping("/manage/edit/{assistanceNo}")
    public String editForm(@PathVariable("assistanceNo") String assistanceNo,
                           Model model, RedirectAttributes redirectAttributes) {
        Assistance assistance = assistanceService.getById(assistanceNo);
        if (assistance == null) {
            redirectAttributes.addFlashAttribute("error",
                    "协助记录 " + assistanceNo + " 不存在或已被删除");
            return "redirect:/assistances";
        }

        boolean doctorKind = assistance.getDoctorNo() != null;
        addFormOptions(model);
        model.addAttribute("assistance", assistance);
        model.addAttribute("formMode", "edit");
        model.addAttribute("assistantType", doctorKind ? TYPE_DOCTOR : TYPE_NURSE);
        model.addAttribute("roleOptions", doctorKind ? DOCTOR_ROLES : NURSE_ROLES);
        model.addAttribute("assistantLabel", doctorKind
                ? labelOf(doctorLabels(), assistance.getDoctorNo(), "未知医生")
                : labelOf(nurseLabels(), assistance.getNurseNo(), "未知护士"));
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "assistance/form";
    }

    /**
     * 保存编辑，仅 ADMIN。
     * 只接收 assistanceNo 与 role，忽略任何用于更换手术或人员的字段。
     */
    @PostMapping("/manage/edit")
    public String update(@RequestParam(name = "assistanceNo", required = false) String assistanceNo,
                         @RequestParam(name = "role", required = false) String role,
                         RedirectAttributes redirectAttributes) {
        String normalizedNo = trimToEmpty(assistanceNo);
        try {
            assistanceService.updateAssistanceRole(normalizedNo, role);
            redirectAttributes.addFlashAttribute("success",
                    "协助记录 " + normalizedNo + " 修改成功");
            return "redirect:/assistances";
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
            return "redirect:/assistances/manage/edit/" + normalizedNo;
        } catch (DataIntegrityViolationException ex) {
            redirectAttributes.addFlashAttribute("error",
                    "协助记录 " + normalizedNo + " 修改失败：数据不满足数据库约束");
            return "redirect:/assistances/manage/edit/" + normalizedNo;
        }
    }

    /**
     * 删除单条协助记录，仅 ADMIN。不级联删除手术、医生或护士。
     */
    @PostMapping("/manage/delete/{assistanceNo}")
    public String delete(@PathVariable("assistanceNo") String assistanceNo,
                         RedirectAttributes redirectAttributes) {
        if (assistanceService.getById(assistanceNo) == null) {
            redirectAttributes.addFlashAttribute("error",
                    "协助记录 " + assistanceNo + " 不存在或已被删除");
            return "redirect:/assistances";
        }
        try {
            assistanceService.removeById(assistanceNo);
        } catch (DataIntegrityViolationException ex) {
            redirectAttributes.addFlashAttribute("error",
                    "协助记录 " + assistanceNo + " 仍被其他业务数据引用，无法删除");
            return "redirect:/assistances";
        }
        redirectAttributes.addFlashAttribute("success", "协助记录 " + assistanceNo + " 已删除");
        return "redirect:/assistances";
    }

    // ================= 数据范围 =================

    private List<Assistance> visibleAssistances(LoginUser loginUser, String surgeryNo, String assistantType) {
        String role = loginUser.getRole();
        String businessId = trimToEmpty(loginUser.getBusinessId());
        String normalizedSurgeryNo = trimToEmpty(surgeryNo);
        String normalizedType = normalizeAssistantType(assistantType);

        LambdaQueryWrapper<Assistance> wrapper = Wrappers.<Assistance>lambdaQuery();
        if (SessionUtils.ROLE_ADMIN.equals(role)) {
            // 管理员不附加人员范围
        } else if (SessionUtils.ROLE_DOCTOR.equals(role) && !businessId.isEmpty()) {
            wrapper.eq(Assistance::getDoctorNo, businessId);
        } else if (SessionUtils.ROLE_NURSE.equals(role) && !businessId.isEmpty()) {
            wrapper.eq(Assistance::getNurseNo, businessId);
        } else {
            // 其他角色或未关联业务编号：不返回任何记录
            return new ArrayList<>();
        }

        if (!normalizedSurgeryNo.isEmpty()) {
            wrapper.eq(Assistance::getSurgeryNo, normalizedSurgeryNo);
        }
        if (TYPE_DOCTOR.equals(normalizedType)) {
            wrapper.isNotNull(Assistance::getDoctorNo);
        } else if (TYPE_NURSE.equals(normalizedType)) {
            wrapper.isNotNull(Assistance::getNurseNo);
        }
        wrapper.orderByAsc(Assistance::getSurgeryNo).orderByAsc(Assistance::getAssistanceNo);
        return assistanceService.list(wrapper);
    }

    // ================= 展示数据 =================

    private void addFormOptions(Model model) {
        model.addAttribute("surgeries", surgeryService.list(
                Wrappers.<Surgery>lambdaQuery().orderByAsc(Surgery::getSurgeryNo)));
        model.addAttribute("doctors", doctorService.list(
                Wrappers.<Doctor>lambdaQuery().orderByAsc(Doctor::getDoctorNo)));
        model.addAttribute("nurses", nurseService.list(
                Wrappers.<Nurse>lambdaQuery().orderByAsc(Nurse::getNurseNo)));
        model.addAttribute("doctorRoles", DOCTOR_ROLES);
        model.addAttribute("nurseRoles", NURSE_ROLES);
    }

    private Map<String, String> surgeryLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (Surgery surgery : surgeryService.list(
                Wrappers.<Surgery>lambdaQuery().orderByAsc(Surgery::getSurgeryNo))) {
            labels.put(surgery.getSurgeryNo(), surgery.getType() + "（" + surgery.getSurgeryNo() + "）");
        }
        return labels;
    }

    private Map<String, String> doctorLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (Doctor doctor : doctorService.list(
                Wrappers.<Doctor>lambdaQuery().orderByAsc(Doctor::getDoctorNo))) {
            labels.put(doctor.getDoctorNo(), doctor.getName() + "（" + doctor.getDoctorNo() + "）");
        }
        return labels;
    }

    private Map<String, String> nurseLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (Nurse nurse : nurseService.list(
                Wrappers.<Nurse>lambdaQuery().orderByAsc(Nurse::getNurseNo))) {
            labels.put(nurse.getNurseNo(), nurse.getName() + "（" + nurse.getNurseNo() + "）");
        }
        return labels;
    }

    private String labelOf(Map<String, String> labels, String no, String unknownPrefix) {
        String label = labels.get(no);
        return label != null ? label : unknownPrefix + "（" + no + "）";
    }

    // ================= 工具方法 =================

    private String backToCreateForm(Model model, String assistanceNo, String surgeryNo,
                                    String assistantType, String assistantNo, String role, String message) {
        Assistance formAssistance = new Assistance();
        formAssistance.setAssistanceNo(trimToEmpty(assistanceNo));
        formAssistance.setSurgeryNo(trimToEmpty(surgeryNo));
        formAssistance.setRole(trimToEmpty(role));
        if (TYPE_DOCTOR.equals(assistantType)) {
            formAssistance.setDoctorNo(assistantNo);
        } else {
            formAssistance.setNurseNo(assistantNo);
        }

        addFormOptions(model);
        model.addAttribute("assistance", formAssistance);
        model.addAttribute("formMode", "create");
        model.addAttribute("assistantType", assistantType);
        model.addAttribute("assistantNoValue", assistantNo);
        model.addAttribute("error", message);
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "assistance/form";
    }

    /**
     * 人员类型归一化：合法值返回 doctor / nurse，其他值返回 null（表示不筛选或由调用方转成友好提示）。
     */
    private String normalizeAssistantType(String assistantType) {
        String normalized = trimToEmpty(assistantType).toLowerCase();
        if (TYPE_DOCTOR.equals(normalized) || TYPE_NURSE.equals(normalized)) {
            return normalized;
        }
        return null;
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}

package com.hospital.management.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Assistance;
import com.hospital.management.entity.Doctor;
import com.hospital.management.entity.Nurse;
import com.hospital.management.entity.Patient;
import com.hospital.management.entity.Surgery;
import com.hospital.management.service.AssistanceService;
import com.hospital.management.service.DoctorService;
import com.hospital.management.service.NurseService;
import com.hospital.management.service.OperatingRoomService;
import com.hospital.management.service.PatientService;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 手术管理。
 * 只读路径 /surgeries/**：ADMIN、DOCTOR、NURSE，数据范围在本类内按角色收敛；
 * 写操作路径 /surgeries/manage/**：仅 ADMIN，由 RoleInterceptor 强制。
 * 本类不维护手术协助记录，只读取展示所需信息；不添加 @Transactional。
 */
@Controller
@RequestMapping("/surgeries")
public class SurgeryController {

    /** 医生可见范围：本人主刀，或本人作为医生参与协助。参数用 {0} 占位符绑定。 */
    private static final String DOCTOR_SCOPE_SQL =
            "surgery_no IN (SELECT surgery_no FROM assistance WHERE doctor_no = {0})";

    /** 护士可见范围：只能依据协助记录，禁止使用 nurse.room_no 推断。 */
    private static final String NURSE_SCOPE_SQL =
            "surgery_no IN (SELECT surgery_no FROM assistance WHERE nurse_no = {0})";

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("H:mm");

    private static final BigDecimal COST_MAX = new BigDecimal("99999999.99");

    private static final int SURGERY_NO_MAX_LENGTH = 20;

    private static final int TYPE_MAX_LENGTH = 50;

    private static final String ACTIVE_MENU = "surgeries";

    private final SurgeryService surgeryService;

    private final AssistanceService assistanceService;

    private final OperatingRoomService operatingRoomService;

    private final DoctorService doctorService;

    private final NurseService nurseService;

    private final PatientService patientService;

    public SurgeryController(SurgeryService surgeryService,
                             AssistanceService assistanceService,
                             OperatingRoomService operatingRoomService,
                             DoctorService doctorService,
                             NurseService nurseService,
                             PatientService patientService) {
        this.surgeryService = surgeryService;
        this.assistanceService = assistanceService;
        this.operatingRoomService = operatingRoomService;
        this.doctorService = doctorService;
        this.nurseService = nurseService;
        this.patientService = patientService;
    }

    @GetMapping
    public String list(Model model, HttpServletRequest request) {
        LoginUser loginUser = SessionUtils.requireLoginUser(request);
        boolean canManage = SessionUtils.ROLE_ADMIN.equals(loginUser.getRole());

        model.addAttribute("surgeries", visibleSurgeries(loginUser));
        model.addAttribute("canManage", canManage);
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "surgery/list";
    }

    @GetMapping("/{surgeryNo}")
    public String detail(@PathVariable("surgeryNo") String surgeryNo, Model model,
                         HttpServletRequest request, RedirectAttributes redirectAttributes) {
        LoginUser loginUser = SessionUtils.requireLoginUser(request);
        Surgery surgery = surgeryService.getById(surgeryNo);
        if (surgery == null) {
            redirectAttributes.addFlashAttribute("error", "手术记录 " + surgeryNo + " 不存在或已被删除");
            return "redirect:/surgeries";
        }
        if (!canView(surgery, loginUser)) {
            redirectAttributes.addFlashAttribute("error", "无权查看手术记录 " + surgeryNo);
            return "redirect:/surgeries";
        }

        List<Assistance> assistances = assistanceService.list(Wrappers.<Assistance>lambdaQuery()
                .eq(Assistance::getSurgeryNo, surgeryNo)
                .orderByAsc(Assistance::getAssistanceNo));

        model.addAttribute("surgery", surgery);
        model.addAttribute("canManage", SessionUtils.ROLE_ADMIN.equals(loginUser.getRole()));
        // 关联对象统一由 Controller 查询后放入 Model，模板不直接调用 Service
        model.addAttribute("operatingRoom", operatingRoomService.getById(surgery.getRoomNo()));
        model.addAttribute("surgeon", doctorService.getById(surgery.getDoctorNo()));
        model.addAttribute("patient", patientService.getById(surgery.getAdmissionNo()));
        model.addAttribute("assistances", assistances);
        model.addAttribute("assistanceLabels", assistanceLabels(assistances));
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "surgery/detail";
    }

    @GetMapping("/manage/new")
    public String createForm(Model model) {
        model.addAttribute("surgery", new Surgery());
        model.addAttribute("surgeryMode", "create");
        model.addAttribute("startTimeValue", "");
        addFormOptions(model);
        return "surgery/form";
    }

    @PostMapping("/manage/save")
    public String save(@RequestParam(name = "surgeryNo", required = false) String surgeryNo,
                       @RequestParam(name = "type", required = false) String type,
                       @RequestParam(name = "surgeryDate", required = false) String surgeryDate,
                       @RequestParam(name = "startTime", required = false) String startTime,
                       @RequestParam(name = "cost", required = false) String cost,
                       @RequestParam(name = "roomNo", required = false) String roomNo,
                       @RequestParam(name = "doctorNo", required = false) String doctorNo,
                       @RequestParam(name = "admissionNo", required = false) String admissionNo,
                       Model model, RedirectAttributes redirectAttributes) {
        try {
            Surgery surgery = new Surgery();
            surgery.setSurgeryNo(requireText(surgeryNo, "手术编号", SURGERY_NO_MAX_LENGTH));
            surgery.setType(requireText(type, "手术类型", TYPE_MAX_LENGTH));
            surgery.setSurgeryDate(requireDate(surgeryDate));
            surgery.setStartTime(parseTime(startTime));
            surgery.setCost(parseCost(cost));
            surgery.setRoomNo(requireText(roomNo, "手术室", 20));
            surgery.setDoctorNo(requireText(doctorNo, "主刀医生", 20));
            surgery.setAdmissionNo(requireText(admissionNo, "住院号", 20));

            requireRoomExists(surgery.getRoomNo());
            requireDoctorExists(surgery.getDoctorNo());
            requirePatientExists(surgery.getAdmissionNo());
            surgeryService.validatePatientStayPeriod(surgery.getAdmissionNo(), surgery.getSurgeryDate());
            requireNoConflict(surgery.getRoomNo(), surgery.getDoctorNo(), surgery.getSurgeryDate(),
                    surgery.getStartTime(), null);

            surgeryService.save(surgery);
            redirectAttributes.addFlashAttribute("success", "手术记录 " + surgery.getSurgeryNo() + " 新增成功");
            return "redirect:/surgeries/" + surgery.getSurgeryNo();
        } catch (DuplicateKeyException ex) {
            return backToCreateForm(model, surgeryNo, type, surgeryDate, startTime, cost, roomNo, doctorNo,
                    admissionNo, "手术编号 " + surgeryNo + " 已存在，请更换编号");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return backToCreateForm(model, surgeryNo, type, surgeryDate, startTime, cost, roomNo, doctorNo,
                    admissionNo, ex.getMessage());
        }
    }

    @GetMapping("/manage/edit/{surgeryNo}")
    public String editForm(@PathVariable("surgeryNo") String surgeryNo, Model model,
                           RedirectAttributes redirectAttributes) {
        Surgery surgery = surgeryService.getById(surgeryNo);
        if (surgery == null) {
            redirectAttributes.addFlashAttribute("error", "手术记录 " + surgeryNo + " 不存在或已被删除");
            return "redirect:/surgeries";
        }
        model.addAttribute("surgery", surgery);
        model.addAttribute("surgeryMode", "edit");
        model.addAttribute("startTimeValue",
                surgery.getStartTime() == null ? "" : surgery.getStartTime().toString());
        addFormOptions(model);
        return "surgery/form";
    }

    /**
     * 修改手术：不接受新的手术编号，也不接受更换患者。
     */
    @PostMapping("/manage/edit")
    public String update(@RequestParam(name = "surgeryNo", required = false) String surgeryNo,
                         @RequestParam(name = "type", required = false) String type,
                         @RequestParam(name = "surgeryDate", required = false) String surgeryDate,
                         @RequestParam(name = "startTime", required = false) String startTime,
                         @RequestParam(name = "cost", required = false) String cost,
                         @RequestParam(name = "roomNo", required = false) String roomNo,
                         @RequestParam(name = "doctorNo", required = false) String doctorNo,
                         RedirectAttributes redirectAttributes) {
        try {
            String normalizedNo = requireText(surgeryNo, "手术编号", SURGERY_NO_MAX_LENGTH);
            Surgery existing = surgeryService.getById(normalizedNo);
            if (existing == null) {
                throw new IllegalStateException("手术记录 " + normalizedNo + " 不存在或已被删除");
            }

            String newType = requireText(type, "手术类型", TYPE_MAX_LENGTH);
            LocalDate newDate = requireDate(surgeryDate);
            LocalTime newStartTime = parseTime(startTime);
            BigDecimal newCost = parseCost(cost);
            String newRoomNo = requireText(roomNo, "手术室", 20);
            String newDoctorNo = requireText(doctorNo, "主刀医生", 20);

            requireRoomExists(newRoomNo);
            requireDoctorExists(newDoctorNo);
            // 患者以数据库中已有记录为准，忽略请求中可能传入的 admissionNo
            surgeryService.validatePatientStayPeriod(existing.getAdmissionNo(), newDate);
            requireNoConflict(newRoomNo, newDoctorNo, newDate, newStartTime, normalizedNo);

            surgeryService.update(Wrappers.<Surgery>lambdaUpdate()
                    .eq(Surgery::getSurgeryNo, normalizedNo)
                    .set(Surgery::getType, newType)
                    .set(Surgery::getSurgeryDate, newDate)
                    .set(Surgery::getStartTime, newStartTime)
                    .set(Surgery::getCost, newCost)
                    .set(Surgery::getRoomNo, newRoomNo)
                    .set(Surgery::getDoctorNo, newDoctorNo));
            redirectAttributes.addFlashAttribute("success", "手术记录 " + normalizedNo + " 修改成功");
            return "redirect:/surgeries/" + normalizedNo;
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
            return "redirect:/surgeries/manage/edit/" + surgeryNo;
        }
    }

    @PostMapping("/manage/delete/{surgeryNo}")
    public String delete(@PathVariable("surgeryNo") String surgeryNo, RedirectAttributes redirectAttributes) {
        Surgery existing = surgeryService.getById(surgeryNo);
        if (existing == null) {
            redirectAttributes.addFlashAttribute("error", "手术记录 " + surgeryNo + " 不存在或已被删除");
            return "redirect:/surgeries";
        }

        long assistanceCount = assistanceService.count(
                Wrappers.<Assistance>lambdaQuery().eq(Assistance::getSurgeryNo, surgeryNo));
        if (assistanceCount > 0) {
            redirectAttributes.addFlashAttribute("error",
                    "手术记录 " + surgeryNo + " 存在 " + assistanceCount + " 条协助记录，无法删除");
            return "redirect:/surgeries/" + surgeryNo;
        }

        try {
            surgeryService.removeById(surgeryNo);
        } catch (DataIntegrityViolationException ex) {
            redirectAttributes.addFlashAttribute("error",
                    "手术记录 " + surgeryNo + " 仍被其他业务数据引用，无法删除");
            return "redirect:/surgeries/" + surgeryNo;
        }
        redirectAttributes.addFlashAttribute("success", "手术记录 " + surgeryNo + " 已删除");
        return "redirect:/surgeries";
    }

    // ================= 数据范围 =================

    private List<Surgery> visibleSurgeries(LoginUser loginUser) {
        if (SessionUtils.ROLE_ADMIN.equals(loginUser.getRole())) {
            return surgeryService.list(orderedQuery());
        }
        if (SessionUtils.ROLE_DOCTOR.equals(loginUser.getRole())) {
            return surgeryService.list(orderedQuery().and(wrapper -> wrapper
                    .eq(Surgery::getDoctorNo, loginUser.getBusinessId())
                    .or()
                    .apply(DOCTOR_SCOPE_SQL, loginUser.getBusinessId())));
        }
        if (SessionUtils.ROLE_NURSE.equals(loginUser.getRole())) {
            return surgeryService.list(orderedQuery()
                    .apply(NURSE_SCOPE_SQL, loginUser.getBusinessId()));
        }
        return new ArrayList<>();
    }

    private com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Surgery> orderedQuery() {
        return Wrappers.<Surgery>lambdaQuery()
                .orderByDesc(Surgery::getSurgeryDate)
                .orderByDesc(Surgery::getStartTime);
    }

    private boolean canView(Surgery surgery, LoginUser loginUser) {
        if (SessionUtils.ROLE_ADMIN.equals(loginUser.getRole())) {
            return true;
        }
        if (SessionUtils.ROLE_DOCTOR.equals(loginUser.getRole())) {
            if (loginUser.getBusinessId() != null && loginUser.getBusinessId().equals(surgery.getDoctorNo())) {
                return true;
            }
            return assistanceService.count(Wrappers.<Assistance>lambdaQuery()
                    .eq(Assistance::getSurgeryNo, surgery.getSurgeryNo())
                    .eq(Assistance::getDoctorNo, loginUser.getBusinessId())) > 0;
        }
        if (SessionUtils.ROLE_NURSE.equals(loginUser.getRole())) {
            return assistanceService.count(Wrappers.<Assistance>lambdaQuery()
                    .eq(Assistance::getSurgeryNo, surgery.getSurgeryNo())
                    .eq(Assistance::getNurseNo, loginUser.getBusinessId())) > 0;
        }
        return false;
    }

    // ================= 校验 =================

    private void requireNoConflict(String roomNo, String doctorNo, LocalDate surgeryDate,
                                   LocalTime startTime, String excludeSurgeryNo) {
        if (surgeryService.hasRoomConflict(roomNo, surgeryDate, startTime, excludeSurgeryNo)) {
            throw new IllegalStateException("手术室 " + roomNo + " 在 " + surgeryDate + " "
                    + startTime + " 已有其他手术，请更换时间或手术室");
        }
        if (surgeryService.hasDoctorConflict(doctorNo, surgeryDate, startTime, excludeSurgeryNo)) {
            throw new IllegalStateException("医生 " + doctorNo + " 在 " + surgeryDate + " "
                    + startTime + " 已有其他主刀手术");
        }
    }

    private void requireRoomExists(String roomNo) {
        if (operatingRoomService.getById(roomNo) == null) {
            throw new IllegalArgumentException("手术室 " + roomNo + " 不存在");
        }
    }

    private void requireDoctorExists(String doctorNo) {
        if (doctorService.getById(doctorNo) == null) {
            throw new IllegalArgumentException("医生 " + doctorNo + " 不存在");
        }
    }

    private void requirePatientExists(String admissionNo) {
        if (patientService.getById(admissionNo) == null) {
            throw new IllegalArgumentException("住院记录 " + admissionNo + " 不存在");
        }
    }

    private String requireText(String value, String label, int maxLength) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(label + "不能为空");
        }
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(label + "长度不能超过 " + maxLength + " 个字符");
        }
        return trimmed;
    }

    private LocalDate requireDate(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("手术日期不能为空");
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("手术日期格式不正确，请使用 yyyy-MM-dd");
        }
    }

    private LocalTime parseTime(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(value.trim(), TIME_FORMATTER);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("开始时间格式不正确，请使用 HH:mm");
        }
    }

    private BigDecimal parseCost(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("手术费用不能为空");
        }
        BigDecimal cost;
        try {
            cost = new BigDecimal(value.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("手术费用格式不正确");
        }
        if (cost.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("手术费用不能为负数");
        }
        if (cost.scale() > 2) {
            throw new IllegalArgumentException("手术费用最多保留两位小数");
        }
        if (cost.compareTo(COST_MAX) > 0) {
            throw new IllegalArgumentException("手术费用超出允许范围");
        }
        return cost;
    }

    private void addFormOptions(Model model) {
        model.addAttribute("operatingRooms", operatingRoomService.list(
                Wrappers.lambdaQuery(com.hospital.management.entity.OperatingRoom.class)
                        .orderByAsc(com.hospital.management.entity.OperatingRoom::getRoomNo)));
        model.addAttribute("doctors", doctorService.list(
                Wrappers.lambdaQuery(Doctor.class).orderByAsc(Doctor::getDoctorNo)));
        model.addAttribute("patients", patientService.list(
                Wrappers.<Patient>lambdaQuery().orderByAsc(Patient::getAdmissionNo)));
        model.addAttribute("activeMenu", ACTIVE_MENU);
    }

    /**
     * 协助人员展示标签：医生用 doctor.name，护士用 nurse.name，缺失时给出可读占位。
     * 一次构建后供详情页直接读取，避免模板自行查库。
     */
    private Map<String, String> assistanceLabels(List<Assistance> assistances) {
        Map<String, String> labels = new LinkedHashMap<>();
        for (Assistance assist : assistances) {
            if (assist.getDoctorNo() != null) {
                Doctor doctor = doctorService.getById(assist.getDoctorNo());
                labels.put(assist.getAssistanceNo(), doctor == null
                        ? "未知医生（" + assist.getDoctorNo() + "）"
                        : doctor.getName() + "（" + assist.getDoctorNo() + "）");
            } else if (assist.getNurseNo() != null) {
                Nurse nurse = nurseService.getById(assist.getNurseNo());
                labels.put(assist.getAssistanceNo(), nurse == null
                        ? "未知护士（" + assist.getNurseNo() + "）"
                        : nurse.getName() + "（" + assist.getNurseNo() + "）");
            }
        }
        return labels;
    }

    private String backToCreateForm(Model model, String surgeryNo, String type, String surgeryDate,
                                    String startTime, String cost, String roomNo, String doctorNo,
                                    String admissionNo, String message) {
        Surgery formSurgery = new Surgery();
        formSurgery.setSurgeryNo(surgeryNo);
        formSurgery.setType(type);
        formSurgery.setRoomNo(roomNo);
        formSurgery.setDoctorNo(doctorNo);
        formSurgery.setAdmissionNo(admissionNo);
        if (surgeryDate != null && !surgeryDate.isBlank()) {
            try {
                formSurgery.setSurgeryDate(LocalDate.parse(surgeryDate.trim()));
            } catch (DateTimeParseException ignored) {
                // 日期格式错误时保留原始文本由模板回显
            }
        }
        if (cost != null && !cost.isBlank()) {
            try {
                formSurgery.setCost(new BigDecimal(cost.trim()));
            } catch (NumberFormatException ignored) {
                // 费用格式错误时保留原始文本由模板回显
            }
        }
        model.addAttribute("surgery", formSurgery);
        model.addAttribute("surgeryMode", "create");
        model.addAttribute("surgeryDateValue", surgeryDate);
        model.addAttribute("startTimeValue", startTime);
        model.addAttribute("costValue", cost);
        model.addAttribute("error", message);
        addFormOptions(model);
        return "surgery/form";
    }
}

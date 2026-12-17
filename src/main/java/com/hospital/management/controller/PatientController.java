package com.hospital.management.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Bed;
import com.hospital.management.entity.Patient;
import com.hospital.management.service.BedService;
import com.hospital.management.service.PatientService;
import com.hospital.management.util.SessionUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * 患者（住院记录）管理。
 * 只读路径 /patients/**：ADMIN、DOCTOR、NURSE，数据范围在本类内按角色收敛；
 * 写操作路径 /patients/manage/**：仅 ADMIN，由 RoleInterceptor 强制。
 * 本类不得添加 @Transactional，入院登记依赖 Service 内的独立事务。
 */
@Controller
@RequestMapping("/patients")
public class PatientController {

    /**
     * 医生经手患者：诊断、主刀手术、处方，以及经由手术协助记录关联的患者。
     * 使用 {0} 占位符由 MyBatis-Plus 绑定参数，不拼接用户输入。
     */
    private static final String DOCTOR_SCOPE_SQL =
            "admission_no IN ("
                    + "SELECT admission_no FROM diagnosis WHERE doctor_no = {0} "
                    + "UNION SELECT admission_no FROM surgery WHERE doctor_no = {0} "
                    + "UNION SELECT admission_no FROM prescription WHERE doctor_no = {0} "
                    + "UNION SELECT s.admission_no FROM surgery s "
                    + "JOIN assistance a ON a.surgery_no = s.surgery_no WHERE a.doctor_no = {0})";

    private static final String ACTIVE_MENU = "patients";

    private final PatientService patientService;

    private final BedService bedService;

    public PatientController(PatientService patientService, BedService bedService) {
        this.patientService = patientService;
        this.bedService = bedService;
    }

    /**
     * 患者列表，按角色收敛数据范围。
     */
    @GetMapping
    public String list(Model model, HttpServletRequest request) {
        LoginUser loginUser = SessionUtils.requireLoginUser(request);
        boolean canManage = SessionUtils.ROLE_ADMIN.equals(loginUser.getRole());

        model.addAttribute("patients", visiblePatients(loginUser));
        model.addAttribute("canManage", canManage);
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "patient/list";
    }

    /**
     * 患者详情，必须二次校验数据范围。
     */
    @GetMapping("/{admissionNo}")
    public String detail(@PathVariable("admissionNo") String admissionNo,
                         Model model, HttpServletRequest request, RedirectAttributes redirectAttributes) {
        LoginUser loginUser = SessionUtils.requireLoginUser(request);
        Patient patient = patientService.getById(admissionNo);
        if (patient == null) {
            redirectAttributes.addFlashAttribute("error", "住院记录 " + admissionNo + " 不存在或已被删除");
            return "redirect:/patients";
        }
        if (!canView(patient, loginUser)) {
            redirectAttributes.addFlashAttribute("error", "无权查看住院记录 " + admissionNo);
            return "redirect:/patients";
        }

        boolean canManage = SessionUtils.ROLE_ADMIN.equals(loginUser.getRole());
        model.addAttribute("patient", patient);
        model.addAttribute("canManage", canManage);
        model.addAttribute("vacantBeds", vacantBeds());
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "patient/detail";
    }

    @GetMapping("/manage/new")
    public String createForm(Model model) {
        model.addAttribute("patient", new Patient());
        model.addAttribute("patientMode", "create");
        model.addAttribute("admissionDateValue", "");
        addFormOptions(model);
        return "patient/form";
    }

    /**
     * 入院登记：住院号由 Service 生成，Controller 不添加事务。
     */
    @PostMapping("/manage/save")
    public String save(@RequestParam(name = "name", required = false) String name,
                       @RequestParam(name = "gender", required = false) String gender,
                       @RequestParam(name = "address", required = false) String address,
                       @RequestParam(name = "admissionDate", required = false) String admissionDate,
                       @RequestParam(name = "bedId", required = false) String bedId,
                       Model model, RedirectAttributes redirectAttributes) {
        LocalDate parsedDate;
        try {
            parsedDate = parseDate(admissionDate);
        } catch (IllegalArgumentException ex) {
            return backToCreateForm(model, name, gender, address, admissionDate, bedId, ex.getMessage());
        }
        if (parsedDate == null) {
            return backToCreateForm(model, name, gender, address, admissionDate, bedId, "入院日期不能为空");
        }

        try {
            Patient patient = patientService.admit(name, gender, address, parsedDate, bedId);
            redirectAttributes.addFlashAttribute("success",
                    "入院登记成功，住院号为 " + patient.getAdmissionNo());
            return "redirect:/patients/" + patient.getAdmissionNo();
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return backToCreateForm(model, name, gender, address, admissionDate, bedId, ex.getMessage());
        }
    }

    @GetMapping("/manage/edit/{admissionNo}")
    public String editForm(@PathVariable("admissionNo") String admissionNo,
                           Model model, RedirectAttributes redirectAttributes) {
        Patient patient = patientService.getById(admissionNo);
        if (patient == null) {
            redirectAttributes.addFlashAttribute("error", "住院记录 " + admissionNo + " 不存在或已被删除");
            return "redirect:/patients";
        }
        model.addAttribute("patient", patient);
        model.addAttribute("patientMode", "edit");
        addFormOptions(model);
        return "patient/form";
    }

    /**
     * 修改基本信息：只接收姓名、性别、地址。
     */
    @PostMapping("/manage/edit")
    public String update(@RequestParam(name = "admissionNo", required = false) String admissionNo,
                         @RequestParam(name = "name", required = false) String name,
                         @RequestParam(name = "gender", required = false) String gender,
                         @RequestParam(name = "address", required = false) String address,
                         RedirectAttributes redirectAttributes) {
        try {
            patientService.updateBasicInfo(admissionNo, name, gender, address);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
            return "redirect:/patients/manage/edit/" + admissionNo;
        }
        redirectAttributes.addFlashAttribute("success", "患者信息修改成功");
        return "redirect:/patients/" + admissionNo;
    }

    @PostMapping("/manage/assign-bed")
    public String assignBed(@RequestParam(name = "admissionNo", required = false) String admissionNo,
                            @RequestParam(name = "bedId", required = false) String bedId,
                            RedirectAttributes redirectAttributes) {
        return executeBedAction(admissionNo, () -> patientService.assignBed(admissionNo, bedId),
                "分床成功", redirectAttributes);
    }

    @PostMapping("/manage/transfer")
    public String transfer(@RequestParam(name = "admissionNo", required = false) String admissionNo,
                           @RequestParam(name = "newBedId", required = false) String newBedId,
                           RedirectAttributes redirectAttributes) {
        return executeBedAction(admissionNo, () -> patientService.transferBed(admissionNo, newBedId),
                "转床成功", redirectAttributes);
    }

    @PostMapping("/manage/discharge")
    public String discharge(@RequestParam(name = "admissionNo", required = false) String admissionNo,
                            @RequestParam(name = "dischargeDate", required = false) String dischargeDate,
                            RedirectAttributes redirectAttributes) {
        LocalDate parsedDate;
        try {
            parsedDate = parseDate(dischargeDate);
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
            return "redirect:/patients/" + admissionNo;
        }
        if (parsedDate == null) {
            redirectAttributes.addFlashAttribute("error", "出院日期不能为空");
            return "redirect:/patients/" + admissionNo;
        }
        return executeBedAction(admissionNo, () -> patientService.discharge(admissionNo, parsedDate),
                "出院办理成功，床位已释放", redirectAttributes);
    }

    @PostMapping("/manage/delete/{admissionNo}")
    public String delete(@PathVariable("admissionNo") String admissionNo, RedirectAttributes redirectAttributes) {
        try {
            patientService.deleteRecord(admissionNo);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
            return "redirect:/patients/" + admissionNo;
        }
        redirectAttributes.addFlashAttribute("success",
                "住院记录 " + admissionNo + " 已删除，该住院号可能被后续记录复用");
        return "redirect:/patients";
    }

    // ================= 数据范围 =================

    private List<Patient> visiblePatients(LoginUser loginUser) {
        if (SessionUtils.ROLE_ADMIN.equals(loginUser.getRole())) {
            return patientService.list(Wrappers.<Patient>lambdaQuery().orderByAsc(Patient::getAdmissionNo));
        }
        if (SessionUtils.ROLE_DOCTOR.equals(loginUser.getRole())) {
            return patientService.list(Wrappers.<Patient>lambdaQuery()
                    .apply(DOCTOR_SCOPE_SQL, loginUser.getBusinessId())
                    .orderByAsc(Patient::getAdmissionNo));
        }
        if (SessionUtils.ROLE_NURSE.equals(loginUser.getRole())) {
            List<String> bedIds = bedIdsOf(loginUser.getBusinessId());
            if (bedIds.isEmpty()) {
                return new ArrayList<>();
            }
            return patientService.list(Wrappers.<Patient>lambdaQuery()
                    .in(Patient::getBedId, bedIds)
                    .isNull(Patient::getDischargeDate)
                    .orderByAsc(Patient::getAdmissionNo));
        }
        return new ArrayList<>();
    }

    private boolean canView(Patient patient, LoginUser loginUser) {
        if (SessionUtils.ROLE_ADMIN.equals(loginUser.getRole())) {
            return true;
        }
        if (SessionUtils.ROLE_DOCTOR.equals(loginUser.getRole())) {
            return patientService.count(Wrappers.<Patient>lambdaQuery()
                    .eq(Patient::getAdmissionNo, patient.getAdmissionNo())
                    .apply(DOCTOR_SCOPE_SQL, loginUser.getBusinessId())) > 0;
        }
        if (SessionUtils.ROLE_NURSE.equals(loginUser.getRole())) {
            return patient.getDischargeDate() == null
                    && patient.getBedId() != null
                    && bedIdsOf(loginUser.getBusinessId()).contains(patient.getBedId());
        }
        return false;
    }

    private List<String> bedIdsOf(String nurseNo) {
        List<String> bedIds = new ArrayList<>();
        for (Bed bed : bedService.list(Wrappers.<Bed>lambdaQuery().eq(Bed::getNurseNo, nurseNo))) {
            bedIds.add(bed.getBedId());
        }
        return bedIds;
    }

    // ================= 页面辅助 =================

    private List<Bed> vacantBeds() {
        return bedService.list(Wrappers.<Bed>lambdaQuery()
                .eq(Bed::getIsVacant, true)
                .orderByAsc(Bed::getBedId));
    }

    private void addFormOptions(Model model) {
        model.addAttribute("vacantBeds", vacantBeds());
        model.addAttribute("activeMenu", ACTIVE_MENU);
    }

    private String backToCreateForm(Model model, String name, String gender, String address,
                                    String admissionDate, String bedId, String message) {
        Patient formPatient = new Patient();
        formPatient.setName(name);
        formPatient.setGender(gender);
        formPatient.setAddress(address);
        formPatient.setBedId(bedId);
        model.addAttribute("patient", formPatient);
        model.addAttribute("patientMode", "create");
        model.addAttribute("admissionDateValue", admissionDate);
        model.addAttribute("error", message);
        addFormOptions(model);
        return "patient/form";
    }

    private String executeBedAction(String admissionNo, Runnable action, String successMessage,
                                    RedirectAttributes redirectAttributes) {
        try {
            action.run();
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
            return "redirect:/patients/" + admissionNo;
        }
        redirectAttributes.addFlashAttribute("success", successMessage);
        return "redirect:/patients/" + admissionNo;
    }

    private LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("日期格式不正确，请使用 yyyy-MM-dd");
        }
    }
}

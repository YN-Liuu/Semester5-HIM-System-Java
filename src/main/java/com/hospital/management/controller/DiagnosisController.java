package com.hospital.management.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Diagnosis;
import com.hospital.management.entity.Doctor;
import com.hospital.management.entity.Patient;
import com.hospital.management.service.DiagnosisService;
import com.hospital.management.service.DoctorService;
import com.hospital.management.service.PatientService;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 诊断记录管理。
 * 只读路径 /diagnoses/**：ADMIN、DOCTOR，数据范围在本类内按角色收敛；
 * 写操作路径 /diagnoses/manage/**：仅 ADMIN。
 * 当前医生身份一律取自 Session，不接受请求参数传入的 doctorNo。
 */
@Controller
@RequestMapping("/diagnoses")
public class DiagnosisController {

    private static final String ACTIVE_MENU = "diagnoses";

    private static final int DIAGNOSIS_NO_MAX_LENGTH = 20;

    private static final int ADMISSION_NO_MAX_LENGTH = 20;

    private static final int DOCTOR_NO_MAX_LENGTH = 20;

    private static final int DEPARTMENT_MAX_LENGTH = 30;

    private static final int DIAGNOSIS_TEXT_MAX_LENGTH = 500;

    private static final DateTimeFormatter DATE_TIME_INPUT_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private final DiagnosisService diagnosisService;

    private final PatientService patientService;

    private final DoctorService doctorService;

    public DiagnosisController(DiagnosisService diagnosisService,
                               PatientService patientService,
                               DoctorService doctorService) {
        this.diagnosisService = diagnosisService;
        this.patientService = patientService;
        this.doctorService = doctorService;
    }

    /**
     * 诊断列表。
     * ADMIN 可看全部；DOCTOR 强制限定本人开具的记录。
     * 所有筛选条件均与角色数据范围做 AND 组合，不能扩大可见范围。
     */
    @GetMapping
    public String list(@RequestParam(name = "admissionNo", required = false) String admissionNo,
                       @RequestParam(name = "doctorNo", required = false) String doctorNo,
                       Model model, HttpServletRequest request) {
        LoginUser loginUser = SessionUtils.requireLoginUser(request);
        String role = loginUser.getRole();
        String admissionNoFilter = trimToEmpty(admissionNo);
        String doctorNoFilter = trimToEmpty(doctorNo);

        List<Diagnosis> diagnoses = new ArrayList<>();
        if (SessionUtils.ROLE_ADMIN.equals(role)) {
            LambdaQueryWrapper<Diagnosis> wrapper = orderedQuery();
            if (!doctorNoFilter.isEmpty()) {
                wrapper.eq(Diagnosis::getDoctorNo, doctorNoFilter);
            }
            if (!admissionNoFilter.isEmpty()) {
                wrapper.eq(Diagnosis::getAdmissionNo, admissionNoFilter);
            }
            diagnoses = diagnosisService.list(wrapper);
        } else if (SessionUtils.ROLE_DOCTOR.equals(role)) {
            String currentDoctorNo = SessionUtils.requireDoctorId(request);
            // 医生只能按本人工号筛选，传入其他医生工号时不查询任何数据
            if (!doctorNoFilter.isEmpty() && !doctorNoFilter.equals(currentDoctorNo)) {
                model.addAttribute("error", "医生只能按本人工号筛选诊断记录");
            } else {
                LambdaQueryWrapper<Diagnosis> wrapper = orderedQuery()
                        .eq(Diagnosis::getDoctorNo, currentDoctorNo);
                if (!admissionNoFilter.isEmpty()) {
                    wrapper.eq(Diagnosis::getAdmissionNo, admissionNoFilter);
                }
                diagnoses = diagnosisService.list(wrapper);
            }
        }

        model.addAttribute("diagnoses", diagnoses);
        model.addAttribute("canManage", SessionUtils.ROLE_ADMIN.equals(role));
        model.addAttribute("patientLabels", patientLabels(diagnoses));
        model.addAttribute("doctorLabels", doctorLabels(diagnoses));
        model.addAttribute("admissionNoFilter", admissionNoFilter);
        model.addAttribute("doctorNoFilter", doctorNoFilter);
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "diagnosis/list";
    }

    /**
     * 诊断详情。
     * DOCTOR 必须二次校验诊断记录的 doctor_no 是否等于当前 Session 中的医生工号。
     */
    @GetMapping("/{diagnosisNo}")
    public String detail(@PathVariable("diagnosisNo") String diagnosisNo, Model model,
                         HttpServletRequest request, RedirectAttributes redirectAttributes) {
        LoginUser loginUser = SessionUtils.requireLoginUser(request);
        Diagnosis diagnosis = diagnosisService.getById(diagnosisNo);
        if (diagnosis == null) {
            redirectAttributes.addFlashAttribute("error",
                    "诊断记录 " + diagnosisNo + " 不存在或已被删除");
            return "redirect:/diagnoses";
        }
        if (!canView(diagnosis, loginUser, request)) {
            redirectAttributes.addFlashAttribute("error", "无权查看诊断记录 " + diagnosisNo);
            return "redirect:/diagnoses";
        }

        model.addAttribute("diagnosis", diagnosis);
        model.addAttribute("patient", patientService.getById(diagnosis.getAdmissionNo()));
        model.addAttribute("doctor", doctorService.getById(diagnosis.getDoctorNo()));
        model.addAttribute("canManage", SessionUtils.ROLE_ADMIN.equals(loginUser.getRole()));
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "diagnosis/detail";
    }

    /**
     * 新增诊断表单，仅 ADMIN 可访问。
     */
    @GetMapping("/manage/new")
    public String createForm(Model model) {
        Diagnosis diagnosis = new Diagnosis();
        model.addAttribute("diagnosis", diagnosis);
        model.addAttribute("diagnosisMode", "create");
        model.addAttribute("diagnosisDateValue", "");
        addFormOptions(model);
        return "diagnosis/form";
    }

    /**
     * 提交新增诊断，仅 ADMIN 可访问。
     */
    @PostMapping("/manage/save")
    public String save(@RequestParam(name = "diagnosisNo", required = false) String diagnosisNo,
                       @RequestParam(name = "admissionNo", required = false) String admissionNo,
                       @RequestParam(name = "doctorNo", required = false) String doctorNo,
                       @RequestParam(name = "department", required = false) String department,
                       @RequestParam(name = "diagnosisText", required = false) String diagnosisText,
                       @RequestParam(name = "diagnosisDate", required = false) String diagnosisDate,
                       Model model, RedirectAttributes redirectAttributes) {
        String no = trimToEmpty(diagnosisNo);
        String patientNo = trimToEmpty(admissionNo);
        String doctorId = trimToEmpty(doctorNo);
        String dept = trimToEmpty(department);
        String text = trimToEmpty(diagnosisText);
        String dateValue = trimToEmpty(diagnosisDate);

        try {
            requireText(no, "诊断编号", DIAGNOSIS_NO_MAX_LENGTH);
            requireText(patientNo, "患者住院号", ADMISSION_NO_MAX_LENGTH);
            requireText(doctorId, "医生工号", DOCTOR_NO_MAX_LENGTH);
            requireText(dept, "科别", DEPARTMENT_MAX_LENGTH);
            requireText(text, "诊断结论", DIAGNOSIS_TEXT_MAX_LENGTH);
            LocalDateTime diagnosisDateTime = parseDateTime(dateValue);

            if (diagnosisService.getById(no) != null) {
                throw new IllegalArgumentException("诊断编号 " + no + " 已存在，请更换编号");
            }
            Patient patient = requirePatient(patientNo);
            requireDoctor(doctorId);
            validateDiagnosisDate(diagnosisDateTime, patient);

            Diagnosis diagnosis = new Diagnosis();
            diagnosis.setDiagnosisNo(no);
            diagnosis.setAdmissionNo(patientNo);
            diagnosis.setDoctorNo(doctorId);
            diagnosis.setDepartment(dept);
            diagnosis.setDiagnosisText(text);
            diagnosis.setDiagnosisDate(diagnosisDateTime);
            boolean saved = diagnosisService.save(diagnosis);
            if (!saved) {
                throw new IllegalStateException("诊断记录保存失败，请重试");
            }

            redirectAttributes.addFlashAttribute("success", "诊断记录 " + no + " 新增成功");
            return "redirect:/diagnoses/" + no;
        } catch (DuplicateKeyException ex) {
            return backToCreateForm(model, no, patientNo, doctorId, dept, text, dateValue,
                    "诊断编号 " + no + " 已存在，请更换编号");
        } catch (DataIntegrityViolationException ex) {
            return backToCreateForm(model, no, patientNo, doctorId, dept, text, dateValue,
                    "诊断记录保存失败，数据不满足数据库约束");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return backToCreateForm(model, no, patientNo, doctorId, dept, text, dateValue,
                    messageOf(ex));
        }
    }

    /**
     * 编辑诊断表单，仅 ADMIN 可访问。
     */
    @GetMapping("/manage/edit/{diagnosisNo}")
    public String editForm(@PathVariable("diagnosisNo") String diagnosisNo, Model model,
                           RedirectAttributes redirectAttributes) {
        Diagnosis diagnosis = diagnosisService.getById(diagnosisNo);
        if (diagnosis == null) {
            redirectAttributes.addFlashAttribute("error",
                    "诊断记录 " + diagnosisNo + " 不存在或已被删除");
            return "redirect:/diagnoses";
        }
        return renderEditForm(model, diagnosis,
                diagnosis.getDepartment(),
                diagnosis.getDiagnosisText(),
                formatInputDate(diagnosis.getDiagnosisDate()),
                null);
    }

    /**
     * 提交编辑诊断，仅 ADMIN 可访问。
     * 仅接收 diagnosisNo、department、diagnosisText、diagnosisDate；
     * admissionNo 与 doctorNo 不接收，关联关系以数据库原记录为准。
     */
    @PostMapping("/manage/edit")
    public String update(@RequestParam(name = "diagnosisNo", required = false) String diagnosisNo,
                         @RequestParam(name = "department", required = false) String department,
                         @RequestParam(name = "diagnosisText", required = false) String diagnosisText,
                         @RequestParam(name = "diagnosisDate", required = false) String diagnosisDate,
                         Model model, RedirectAttributes redirectAttributes) {
        String no = trimToEmpty(diagnosisNo);
        if (no.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "诊断编号不能为空");
            return "redirect:/diagnoses";
        }
        Diagnosis existing = diagnosisService.getById(no);
        if (existing == null) {
            redirectAttributes.addFlashAttribute("error",
                    "诊断记录 " + no + " 不存在或已被删除");
            return "redirect:/diagnoses";
        }

        String dept = trimToEmpty(department);
        String text = trimToEmpty(diagnosisText);
        String dateValue = trimToEmpty(diagnosisDate);

        try {
            requireText(dept, "科别", DEPARTMENT_MAX_LENGTH);
            requireText(text, "诊断结论", DIAGNOSIS_TEXT_MAX_LENGTH);
            LocalDateTime diagnosisDateTime = parseDateTime(dateValue);
            Patient patient = requirePatient(existing.getAdmissionNo());
            validateDiagnosisDate(diagnosisDateTime, patient);

            boolean updated = diagnosisService.lambdaUpdate()
                    .eq(Diagnosis::getDiagnosisNo, no)
                    .set(Diagnosis::getDepartment, dept)
                    .set(Diagnosis::getDiagnosisText, text)
                    .set(Diagnosis::getDiagnosisDate, diagnosisDateTime)
                    .update();
            if (!updated) {
                throw new IllegalStateException("诊断记录 " + no + " 修改失败，请重试");
            }

            redirectAttributes.addFlashAttribute("success", "诊断记录 " + no + " 修改成功");
            return "redirect:/diagnoses/" + no;
        } catch (DataIntegrityViolationException ex) {
            return renderEditForm(model, existing, dept, text, dateValue,
                    "诊断记录修改失败，数据不满足数据库约束");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return renderEditForm(model, existing, dept, text, dateValue, messageOf(ex));
        }
    }

    /**
     * 删除单条诊断，仅 ADMIN 可访问。
     * 只删除 diagnosis 记录，不级联删除患者、医生或其他业务数据。
     */
    @PostMapping("/manage/delete/{diagnosisNo}")
    public String delete(@PathVariable("diagnosisNo") String diagnosisNo,
                         RedirectAttributes redirectAttributes) {
        if (diagnosisService.getById(diagnosisNo) == null) {
            redirectAttributes.addFlashAttribute("error",
                    "诊断记录 " + diagnosisNo + " 不存在或已被删除");
            return "redirect:/diagnoses";
        }

        try {
            boolean removed = diagnosisService.removeById(diagnosisNo);
            if (!removed) {
                redirectAttributes.addFlashAttribute("error",
                        "诊断记录 " + diagnosisNo + " 删除失败，记录可能已被删除，请刷新后重试");
                return "redirect:/diagnoses";
            }
        } catch (DataIntegrityViolationException ex) {
            redirectAttributes.addFlashAttribute("error",
                    "诊断记录 " + diagnosisNo + " 仍被其他业务数据引用，无法删除");
            return "redirect:/diagnoses";
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("error",
                    "诊断记录 " + diagnosisNo + " 删除失败，请稍后重试");
            return "redirect:/diagnoses";
        }

        redirectAttributes.addFlashAttribute("success",
                "诊断记录 " + diagnosisNo + " 已删除");
        return "redirect:/diagnoses";
    }

    private String backToCreateForm(Model model, String diagnosisNo, String admissionNo,
                                    String doctorNo, String department, String diagnosisText,
                                    String diagnosisDateValue, String error) {
        Diagnosis diagnosis = new Diagnosis();
        diagnosis.setDiagnosisNo(diagnosisNo);
        diagnosis.setAdmissionNo(admissionNo);
        diagnosis.setDoctorNo(doctorNo);
        diagnosis.setDepartment(department);
        diagnosis.setDiagnosisText(diagnosisText);
        model.addAttribute("diagnosis", diagnosis);
        model.addAttribute("diagnosisMode", "create");
        model.addAttribute("diagnosisDateValue", diagnosisDateValue);
        model.addAttribute("error", error);
        addFormOptions(model);
        return "diagnosis/form";
    }

    private String renderEditForm(Model model, Diagnosis existing, String department,
                                  String diagnosisText, String diagnosisDateValue, String error) {
        Diagnosis diagnosis = new Diagnosis();
        diagnosis.setDiagnosisNo(existing.getDiagnosisNo());
        diagnosis.setAdmissionNo(existing.getAdmissionNo());
        diagnosis.setDoctorNo(existing.getDoctorNo());
        diagnosis.setDepartment(department);
        diagnosis.setDiagnosisText(diagnosisText);
        model.addAttribute("diagnosis", diagnosis);
        model.addAttribute("diagnosisMode", "edit");
        model.addAttribute("diagnosisDateValue", diagnosisDateValue);
        model.addAttribute("selectedPatient", patientService.getById(existing.getAdmissionNo()));
        model.addAttribute("selectedDoctor", doctorService.getById(existing.getDoctorNo()));
        if (error != null) {
            model.addAttribute("error", error);
        }
        addFormOptions(model);
        return "diagnosis/form";
    }

    private void addFormOptions(Model model) {
        model.addAttribute("patients", patientService.list(Wrappers.<Patient>lambdaQuery()
                .orderByAsc(Patient::getAdmissionNo)));
        model.addAttribute("doctors", doctorService.list(Wrappers.<Doctor>lambdaQuery()
                .orderByAsc(Doctor::getDoctorNo)));
        model.addAttribute("activeMenu", ACTIVE_MENU);
    }

    private Patient requirePatient(String admissionNo) {
        Patient patient = patientService.getById(admissionNo);
        if (patient == null) {
            throw new IllegalArgumentException("住院记录 " + admissionNo + " 不存在");
        }
        return patient;
    }

    private Doctor requireDoctor(String doctorNo) {
        Doctor doctor = doctorService.getById(doctorNo);
        if (doctor == null) {
            throw new IllegalArgumentException("医生 " + doctorNo + " 不存在");
        }
        return doctor;
    }

    private void validateDiagnosisDate(LocalDateTime diagnosisDate, Patient patient) {
        if (diagnosisDate.isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("诊断日期时间不能是未来时间");
        }
        LocalDate diagnosisDay = diagnosisDate.toLocalDate();
        if (patient.getAdmissionDate() != null
                && diagnosisDay.isBefore(patient.getAdmissionDate())) {
            throw new IllegalArgumentException(
                    "诊断日期不能早于入院日期 " + patient.getAdmissionDate());
        }
        if (patient.getDischargeDate() != null
                && diagnosisDay.isAfter(patient.getDischargeDate())) {
            throw new IllegalArgumentException(
                    "诊断日期不能晚于出院日期 " + patient.getDischargeDate());
        }
    }

    private void requireText(String value, String label, int maxLength) {
        if (value.isEmpty()) {
            throw new IllegalArgumentException(label + "不能为空");
        }
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(label + "长度不能超过 " + maxLength + " 个字符");
        }
    }

    private LocalDateTime parseDateTime(String value) {
        if (value.isEmpty()) {
            throw new IllegalArgumentException("诊断日期时间不能为空");
        }
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("诊断日期时间格式不正确，请使用 yyyy-MM-ddTHH:mm");
        }
    }

    private String formatInputDate(LocalDateTime value) {
        return value == null ? "" : value.format(DATE_TIME_INPUT_FORMATTER);
    }

    private String messageOf(RuntimeException ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? "操作失败，请检查输入" : message;
    }

    private LambdaQueryWrapper<Diagnosis> orderedQuery() {
        return Wrappers.<Diagnosis>lambdaQuery()
                .orderByDesc(Diagnosis::getDiagnosisDate)
                .orderByDesc(Diagnosis::getDiagnosisNo);
    }

    private boolean canView(Diagnosis diagnosis, LoginUser loginUser, HttpServletRequest request) {
        if (SessionUtils.ROLE_ADMIN.equals(loginUser.getRole())) {
            return true;
        }
        if (SessionUtils.ROLE_DOCTOR.equals(loginUser.getRole())) {
            String currentDoctorNo = SessionUtils.requireDoctorId(request);
            return currentDoctorNo.equals(diagnosis.getDoctorNo());
        }
        return false;
    }

    /**
     * 患者标签只针对当前可见诊断记录涉及的患者构建，避免向医生暴露全部患者。
     */
    private Map<String, String> patientLabels(List<Diagnosis> diagnoses) {
        Map<String, String> labels = new LinkedHashMap<>();
        for (Diagnosis diagnosis : diagnoses) {
            String admissionNo = diagnosis.getAdmissionNo();
            if (admissionNo == null || labels.containsKey(admissionNo)) {
                continue;
            }
            Patient patient = patientService.getById(admissionNo);
            if (patient == null) {
                labels.put(admissionNo, "未知患者（" + admissionNo + "）");
            } else {
                String status = patient.getDischargeDate() == null ? "在院" : "已出院";
                labels.put(admissionNo,
                        patient.getName() + "（" + admissionNo + "，" + status + "）");
            }
        }
        return labels;
    }

    private Map<String, String> doctorLabels(List<Diagnosis> diagnoses) {
        Map<String, String> labels = new LinkedHashMap<>();
        for (Diagnosis diagnosis : diagnoses) {
            String doctorNo = diagnosis.getDoctorNo();
            if (doctorNo == null || labels.containsKey(doctorNo)) {
                continue;
            }
            Doctor doctor = doctorService.getById(doctorNo);
            labels.put(doctorNo, doctor == null
                    ? "未知医生（" + doctorNo + "）"
                    : doctor.getName() + "（" + doctorNo + "）");
        }
        return labels;
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}

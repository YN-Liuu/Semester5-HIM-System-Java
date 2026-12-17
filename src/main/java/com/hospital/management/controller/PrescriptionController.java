package com.hospital.management.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Doctor;
import com.hospital.management.entity.Patient;
import com.hospital.management.entity.Prescription;
import com.hospital.management.service.DoctorService;
import com.hospital.management.service.PatientService;
import com.hospital.management.service.PrescriptionService;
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
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 处方药品明细管理。
 * 只读路径 /prescriptions/**：ADMIN、DOCTOR，数据范围在本类内按角色收敛；
 * 写操作路径 /prescriptions/manage/**：仅 ADMIN。
 * 一条记录代表一张处方中的一种药品，处方编号在多行间可重复。
 */
@Controller
@RequestMapping("/prescriptions")
public class PrescriptionController {

    private static final String ACTIVE_MENU = "prescriptions";

    private final PrescriptionService prescriptionService;

    private final PatientService patientService;

    private final DoctorService doctorService;

    public PrescriptionController(PrescriptionService prescriptionService,
                                  PatientService patientService,
                                  DoctorService doctorService) {
        this.prescriptionService = prescriptionService;
        this.patientService = patientService;
        this.doctorService = doctorService;
    }

    /**
     * 处方明细列表。
     * ADMIN 可看全部；DOCTOR 强制限定本人开具的记录，且不能用医生工号参数扩大范围。
     */
    @GetMapping
    public String list(@RequestParam(name = "prescriptionNo", required = false) String prescriptionNo,
                       @RequestParam(name = "admissionNo", required = false) String admissionNo,
                       @RequestParam(name = "doctorNo", required = false) String doctorNo,
                       Model model, HttpServletRequest request) {
        LoginUser loginUser = SessionUtils.requireLoginUser(request);
        String role = loginUser.getRole();
        String prescriptionNoFilter = trimToEmpty(prescriptionNo);
        String admissionNoFilter = trimToEmpty(admissionNo);
        String doctorNoFilter = trimToEmpty(doctorNo);

        List<Prescription> lines = new ArrayList<>();
        if (SessionUtils.ROLE_ADMIN.equals(role)) {
            LambdaQueryWrapper<Prescription> wrapper = orderedQuery();
            if (!prescriptionNoFilter.isEmpty()) {
                wrapper.eq(Prescription::getPrescriptionNo, prescriptionNoFilter);
            }
            if (!admissionNoFilter.isEmpty()) {
                wrapper.eq(Prescription::getAdmissionNo, admissionNoFilter);
            }
            if (!doctorNoFilter.isEmpty()) {
                wrapper.eq(Prescription::getDoctorNo, doctorNoFilter);
            }
            lines = prescriptionService.list(wrapper);
        } else if (SessionUtils.ROLE_DOCTOR.equals(role)) {
            String currentDoctorNo = SessionUtils.requireDoctorId(request);
            if (!doctorNoFilter.isEmpty() && !doctorNoFilter.equals(currentDoctorNo)) {
                model.addAttribute("error", "医生只能按本人工号筛选处方记录");
            } else {
                LambdaQueryWrapper<Prescription> wrapper = orderedQuery()
                        .eq(Prescription::getDoctorNo, currentDoctorNo);
                if (!prescriptionNoFilter.isEmpty()) {
                    wrapper.eq(Prescription::getPrescriptionNo, prescriptionNoFilter);
                }
                if (!admissionNoFilter.isEmpty()) {
                    wrapper.eq(Prescription::getAdmissionNo, admissionNoFilter);
                }
                lines = prescriptionService.list(wrapper);
            }
        }

        model.addAttribute("prescriptions", lines);
        model.addAttribute("canManage", SessionUtils.ROLE_ADMIN.equals(role));
        model.addAttribute("patientLabels", patientLabels(lines));
        model.addAttribute("doctorLabels", doctorLabels(lines));
        model.addAttribute("count", lines.size());
        model.addAttribute("totalCost", totalCost(lines));
        model.addAttribute("prescriptionNoFilter", prescriptionNoFilter);
        model.addAttribute("admissionNoFilter", admissionNoFilter);
        model.addAttribute("doctorNoFilter", doctorNoFilter);
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "prescription/list";
    }

    /**
     * 处方明细详情。
     * DOCTOR 必须二次校验明细的 doctor_no 是否等于当前 Session 中的医生工号。
     */
    @GetMapping("/{id}")
    public String detail(@PathVariable("id") Long id, Model model,
                         HttpServletRequest request, RedirectAttributes redirectAttributes) {
        LoginUser loginUser = SessionUtils.requireLoginUser(request);
        Prescription line = prescriptionService.getById(id);
        if (line == null) {
            redirectAttributes.addFlashAttribute("error",
                    "处方明细 " + id + " 不存在或已被删除");
            return "redirect:/prescriptions";
        }
        if (!canView(line, loginUser, request)) {
            redirectAttributes.addFlashAttribute("error", "无权查看处方明细 " + id);
            return "redirect:/prescriptions";
        }

        model.addAttribute("prescription", line);
        model.addAttribute("patient", patientService.getById(line.getAdmissionNo()));
        model.addAttribute("doctor", doctorService.getById(line.getDoctorNo()));
        model.addAttribute("canManage", SessionUtils.ROLE_ADMIN.equals(loginUser.getRole()));
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "prescription/detail";
    }

    /**
     * 新增处方明细表单，仅 ADMIN 可访问。
     */
    @GetMapping("/manage/create")
    public String createForm(Model model, HttpServletRequest request) {
        return renderCreateForm(model, request, "", "", "", "", "", "", "", null);
    }

    /**
     * 提交新增处方明细，仅 ADMIN 可访问。
     * 处方编号由管理员手工填写，同一编号允许出现多条不同药品明细。
     */
    @PostMapping("/manage")
    public String create(@RequestParam(name = "prescriptionNo", required = false) String prescriptionNo,
                         @RequestParam(name = "drugName", required = false) String drugName,
                         @RequestParam(name = "spec", required = false) String spec,
                         @RequestParam(name = "quantity", required = false) String quantityValue,
                         @RequestParam(name = "cost", required = false) String costValue,
                         @RequestParam(name = "admissionNo", required = false) String admissionNo,
                         @RequestParam(name = "doctorNo", required = false) String doctorNo,
                         Model model, HttpServletRequest request,
                         RedirectAttributes redirectAttributes) {
        String normalizedNo = trimToEmpty(prescriptionNo);
        String normalizedDrug = trimToEmpty(drugName);
        String normalizedSpec = trimToEmpty(spec);
        String normalizedAdmissionNo = trimToEmpty(admissionNo);
        String normalizedDoctorNo = trimToEmpty(doctorNo);

        try {
            Integer quantity = parseQuantity(quantityValue);
            BigDecimal cost = parseCost(costValue);
            Prescription saved = prescriptionService.createLine(normalizedNo, normalizedDrug,
                    normalizedSpec, quantity, cost, normalizedAdmissionNo, normalizedDoctorNo);
            redirectAttributes.addFlashAttribute("success",
                    "处方 " + saved.getPrescriptionNo() + " 的药品明细新增成功");
            return "redirect:/prescriptions/" + saved.getId();
        } catch (DuplicateKeyException ex) {
            return renderCreateForm(model, request, normalizedNo, normalizedDrug, normalizedSpec,
                    trimToEmpty(quantityValue), trimToEmpty(costValue), normalizedAdmissionNo,
                    normalizedDoctorNo,
                    "处方 " + normalizedNo + " 中已存在药品 " + normalizedDrug
                            + "（规格：" + specLabel(normalizedSpec) + "），请勿重复添加");
        } catch (DataIntegrityViolationException ex) {
            return renderCreateForm(model, request, normalizedNo, normalizedDrug, normalizedSpec,
                    trimToEmpty(quantityValue), trimToEmpty(costValue), normalizedAdmissionNo,
                    normalizedDoctorNo, "处方明细保存失败，数据不满足数据库约束");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return renderCreateForm(model, request, normalizedNo, normalizedDrug, normalizedSpec,
                    trimToEmpty(quantityValue), trimToEmpty(costValue), normalizedAdmissionNo,
                    normalizedDoctorNo, messageOf(ex));
        }
    }

    /**
     * 编辑处方明细表单，仅 ADMIN 可访问。
     */
    @GetMapping("/manage/{id}/edit")
    public String editForm(@PathVariable("id") Long id, Model model,
                           RedirectAttributes redirectAttributes) {
        Prescription line = prescriptionService.getById(id);
        if (line == null) {
            redirectAttributes.addFlashAttribute("error",
                    "处方明细 " + id + " 不存在或已被删除");
            return "redirect:/prescriptions";
        }
        return renderEditForm(model, line, line.getDrugName(), line.getSpec(),
                stringOf(line.getQuantity()), stringOf(line.getCost()), null);
    }

    /**
     * 提交编辑处方明细，仅 ADMIN 可访问。
     * 只接收 drugName、spec、quantity、cost；处方编号、患者、医生与时间戳不在接收范围内，
     * 客户端伪造这些参数不会影响原记录。
     */
    @PostMapping("/manage/{id}")
    public String update(@PathVariable("id") Long id,
                         @RequestParam(name = "drugName", required = false) String drugName,
                         @RequestParam(name = "spec", required = false) String spec,
                         @RequestParam(name = "quantity", required = false) String quantityValue,
                         @RequestParam(name = "cost", required = false) String costValue,
                         Model model, RedirectAttributes redirectAttributes) {
        Prescription existing = prescriptionService.getById(id);
        if (existing == null) {
            redirectAttributes.addFlashAttribute("error",
                    "处方明细 " + id + " 不存在或已被删除");
            return "redirect:/prescriptions";
        }

        String normalizedDrug = trimToEmpty(drugName);
        String normalizedSpec = trimToEmpty(spec);

        try {
            Integer quantity = parseQuantity(quantityValue);
            BigDecimal cost = parseCost(costValue);
            prescriptionService.updateLine(id, normalizedDrug, normalizedSpec, quantity, cost);
            redirectAttributes.addFlashAttribute("success", "处方明细 " + id + " 修改成功");
            return "redirect:/prescriptions/" + id;
        } catch (DuplicateKeyException ex) {
            return renderEditForm(model, existing, normalizedDrug, normalizedSpec,
                    trimToEmpty(quantityValue), trimToEmpty(costValue),
                    "处方 " + existing.getPrescriptionNo() + " 中已存在药品 " + normalizedDrug
                            + "（规格：" + specLabel(normalizedSpec) + "），请勿重复添加");
        } catch (DataIntegrityViolationException ex) {
            return renderEditForm(model, existing, normalizedDrug, normalizedSpec,
                    trimToEmpty(quantityValue), trimToEmpty(costValue),
                    "处方明细修改失败，数据不满足数据库约束");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return renderEditForm(model, existing, normalizedDrug, normalizedSpec,
                    trimToEmpty(quantityValue), trimToEmpty(costValue), messageOf(ex));
        }
    }

    /**
     * 删除单条处方明细，仅 ADMIN 可访问。
     * 只删除指定 id 对应的那一行，不按处方编号整单删除，也不级联删除患者或医生。
     */
    @PostMapping("/manage/{id}/delete")
    public String delete(@PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
        try {
            prescriptionService.deleteLine(id);
        } catch (DataIntegrityViolationException ex) {
            redirectAttributes.addFlashAttribute("error",
                    "处方明细 " + id + " 仍被其他业务数据引用，无法删除");
            return "redirect:/prescriptions";
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("error", messageOf(ex));
            return "redirect:/prescriptions";
        }
        redirectAttributes.addFlashAttribute("success", "处方明细 " + id + " 已删除");
        return "redirect:/prescriptions";
    }

    // ================= 表单渲染 =================

    private String renderCreateForm(Model model, HttpServletRequest request, String prescriptionNo,
                                    String drugName, String spec, String quantityValue,
                                    String costValue, String admissionNo, String doctorNo,
                                    String error) {
        Prescription line = new Prescription();
        line.setPrescriptionNo(prescriptionNo);
        line.setDrugName(drugName);
        line.setSpec(spec);
        line.setAdmissionNo(admissionNo);
        line.setDoctorNo(doctorNo);
        model.addAttribute("prescription", line);
        model.addAttribute("prescriptionMode", "create");
        model.addAttribute("quantityValue", quantityValue);
        model.addAttribute("costValue", costValue);
        addFormOptions(model);
        return attachError(model, error);
    }

    private String renderEditForm(Model model, Prescription existing, String drugName, String spec,
                                  String quantityValue, String costValue, String error) {
        Prescription line = new Prescription();
        line.setId(existing.getId());
        line.setPrescriptionNo(existing.getPrescriptionNo());
        line.setAdmissionNo(existing.getAdmissionNo());
        line.setDoctorNo(existing.getDoctorNo());
        line.setDrugName(drugName);
        line.setSpec(spec);
        model.addAttribute("prescription", line);
        model.addAttribute("prescriptionMode", "edit");
        model.addAttribute("quantityValue", quantityValue);
        model.addAttribute("costValue", costValue);
        model.addAttribute("selectedPatient", patientService.getById(existing.getAdmissionNo()));
        model.addAttribute("selectedDoctor", doctorService.getById(existing.getDoctorNo()));
        addFormOptions(model);
        return attachError(model, error);
    }

    private String attachError(Model model, String error) {
        if (error != null) {
            model.addAttribute("error", error);
        }
        return "prescription/form";
    }

    private void addFormOptions(Model model) {
        model.addAttribute("patients", patientService.list(Wrappers.<Patient>lambdaQuery()
                .orderByAsc(Patient::getAdmissionNo)));
        model.addAttribute("doctors", doctorService.list(Wrappers.<Doctor>lambdaQuery()
                .orderByAsc(Doctor::getDoctorNo)));
        model.addAttribute("activeMenu", ACTIVE_MENU);
    }

    // ================= 参数解析 =================

    private Integer parseQuantity(String value) {
        String raw = trimToEmpty(value);
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("数量不能为空");
        }
        try {
            return Integer.valueOf(raw);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("数量必须为正整数");
        }
    }

    private BigDecimal parseCost(String value) {
        String raw = trimToEmpty(value);
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("金额不能为空");
        }
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("金额格式不正确");
        }
    }

    // ================= 数据范围与辅助 =================

    private boolean canView(Prescription line, LoginUser loginUser, HttpServletRequest request) {
        if (SessionUtils.ROLE_ADMIN.equals(loginUser.getRole())) {
            return true;
        }
        if (SessionUtils.ROLE_DOCTOR.equals(loginUser.getRole())) {
            return SessionUtils.requireDoctorId(request).equals(line.getDoctorNo());
        }
        return false;
    }

    private LambdaQueryWrapper<Prescription> orderedQuery() {
        return Wrappers.<Prescription>lambdaQuery()
                .orderByDesc(Prescription::getCreatedAt)
                .orderByDesc(Prescription::getId);
    }

    private BigDecimal totalCost(List<Prescription> lines) {
        BigDecimal total = BigDecimal.ZERO;
        for (Prescription line : lines) {
            if (line.getCost() != null) {
                total = total.add(line.getCost());
            }
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 患者标签只针对当前可见明细涉及的患者构建，避免向医生暴露全部患者。
     */
    private Map<String, String> patientLabels(List<Prescription> lines) {
        Map<String, String> labels = new LinkedHashMap<>();
        for (Prescription line : lines) {
            String admissionNo = line.getAdmissionNo();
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

    private Map<String, String> doctorLabels(List<Prescription> lines) {
        Map<String, String> labels = new LinkedHashMap<>();
        for (Prescription line : lines) {
            String doctorNo = line.getDoctorNo();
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

    private String specLabel(String spec) {
        return spec == null || spec.isEmpty() ? "无规格" : spec;
    }

    private String stringOf(Integer value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String stringOf(BigDecimal value) {
        return value == null ? "" : value.toPlainString();
    }

    private String messageOf(RuntimeException ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? "操作失败，请检查输入" : message;
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}

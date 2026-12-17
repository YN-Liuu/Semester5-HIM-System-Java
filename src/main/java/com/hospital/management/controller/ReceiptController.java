package com.hospital.management.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.management.dto.LoginUser;
import com.hospital.management.entity.Patient;
import com.hospital.management.entity.Receipt;
import com.hospital.management.service.PatientService;
import com.hospital.management.service.ReceiptService;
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
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 收费记录只读管理，仅 ADMIN 可访问。
 * 本阶段不提供新增、编辑、删除、退款等财务写操作。
 */
@Controller
@RequestMapping("/receipts")
public class ReceiptController {

    private static final String ACTIVE_MENU = "receipts";

    private final ReceiptService receiptService;

    private final PatientService patientService;

    public ReceiptController(ReceiptService receiptService, PatientService patientService) {
        this.receiptService = receiptService;
        this.patientService = patientService;
    }

    /**
     * 收费列表。
     * 支持住院号、收款日期起止筛选，条件全部使用 AND 组合，日期边界包含当天。
     */
    @GetMapping
    public String list(@RequestParam(name = "admissionNo", required = false) String admissionNo,
                       @RequestParam(name = "startDate", required = false) String startDate,
                       @RequestParam(name = "endDate", required = false) String endDate,
                       Model model) {
        String admissionNoFilter = trimToEmpty(admissionNo);
        String startDateFilter = trimToEmpty(startDate);
        String endDateFilter = trimToEmpty(endDate);

        LocalDate start = null;
        LocalDate end = null;
        String error = null;

        if (!startDateFilter.isEmpty()) {
            try {
                start = LocalDate.parse(startDateFilter);
            } catch (DateTimeParseException ex) {
                error = "开始日期格式不正确，请使用 yyyy-MM-dd";
            }
        }
        if (error == null && !endDateFilter.isEmpty()) {
            try {
                end = LocalDate.parse(endDateFilter);
            } catch (DateTimeParseException ex) {
                error = "结束日期格式不正确，请使用 yyyy-MM-dd";
            }
        }
        if (error == null && start != null && end != null && start.isAfter(end)) {
            error = "开始日期不能晚于结束日期";
        }

        List<Receipt> receipts = new ArrayList<>();
        if (error == null) {
            LambdaQueryWrapper<Receipt> wrapper = Wrappers.<Receipt>lambdaQuery()
                    .orderByDesc(Receipt::getPayDate)
                    .orderByDesc(Receipt::getReceiptNo);
            if (!admissionNoFilter.isEmpty()) {
                wrapper.eq(Receipt::getAdmissionNo, admissionNoFilter);
            }
            if (start != null) {
                wrapper.ge(Receipt::getPayDate, start);
            }
            if (end != null) {
                wrapper.le(Receipt::getPayDate, end);
            }
            receipts = receiptService.list(wrapper);
        }

        model.addAttribute("receipts", receipts);
        model.addAttribute("patientMap", patientMap(receipts));
        model.addAttribute("count", receipts.size());
        model.addAttribute("totalAmount", totalAmount(receipts));
        model.addAttribute("admissionNoFilter", admissionNoFilter);
        model.addAttribute("startDateFilter", startDateFilter);
        model.addAttribute("endDateFilter", endDateFilter);
        if (error != null) {
            model.addAttribute("error", error);
        }
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "receipt/list";
    }

    /**
     * 收费详情，仅 ADMIN 可访问。
     */
    @GetMapping("/{receiptNo}")
    public String detail(@PathVariable("receiptNo") String receiptNo, Model model,
                         RedirectAttributes redirectAttributes) {
        Receipt receipt = receiptService.getById(receiptNo);
        if (receipt == null) {
            redirectAttributes.addFlashAttribute("error",
                    "收据 " + receiptNo + " 不存在或已被删除");
            return "redirect:/receipts";
        }

        model.addAttribute("receipt", receipt);
        model.addAttribute("patient", patientService.getById(receipt.getAdmissionNo()));
        model.addAttribute("activeMenu", ACTIVE_MENU);
        return "receipt/detail";
    }

    /**
     * 新增收费表单，仅 ADMIN 可访问。
     */
    @GetMapping("/manage/create")
    public String createForm(Model model, HttpServletRequest request) {
        return renderCreateForm(model, request, "", "", "", "", "", null);
    }

    /**
     * 提交新增收费，仅 ADMIN 可访问。
     * cashier 不由请求参数接收，始终取当前 Session 中的 LoginUser.username。
     */
    @PostMapping("/manage")
    public String create(@RequestParam(name = "receiptNo", required = false) String receiptNo,
                         @RequestParam(name = "item", required = false) String item,
                         @RequestParam(name = "amount", required = false) String amount,
                         @RequestParam(name = "admissionNo", required = false) String admissionNo,
                         @RequestParam(name = "payDate", required = false) String payDate,
                         Model model, HttpServletRequest request,
                         RedirectAttributes redirectAttributes) {
        LoginUser loginUser = SessionUtils.requireLoginUser(request);
        String cashier = loginUser.getUsername();
        String normalizedNo = trimToEmpty(receiptNo);
        String normalizedItem = trimToEmpty(item);
        String amountValue = trimToEmpty(amount);
        String normalizedAdmissionNo = trimToEmpty(admissionNo);
        String payDateValue = trimToEmpty(payDate);

        try {
            BigDecimal amountNumber = parseAmount(amountValue);
            LocalDate payDateNumber = parsePayDate(payDateValue);
            receiptService.createReceipt(normalizedNo, normalizedItem, amountNumber,
                    normalizedAdmissionNo, payDateNumber, cashier);
            redirectAttributes.addFlashAttribute("success",
                    "收费记录 " + normalizedNo + " 新增成功");
            return "redirect:/receipts";
        } catch (DuplicateKeyException ex) {
            return renderCreateForm(model, request, normalizedNo, normalizedItem, amountValue,
                    normalizedAdmissionNo, payDateValue,
                    "收据编号 " + normalizedNo + " 已存在，请更换编号");
        } catch (DataIntegrityViolationException ex) {
            return renderCreateForm(model, request, normalizedNo, normalizedItem, amountValue,
                    normalizedAdmissionNo, payDateValue,
                    "收费记录保存失败，数据不满足数据库约束");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return renderCreateForm(model, request, normalizedNo, normalizedItem, amountValue,
                    normalizedAdmissionNo, payDateValue, messageOf(ex));
        } catch (RuntimeException ex) {
            return renderCreateForm(model, request, normalizedNo, normalizedItem, amountValue,
                    normalizedAdmissionNo, payDateValue, "收费记录保存失败，请稍后重试");
        }
    }

    private String renderCreateForm(Model model, HttpServletRequest request, String receiptNo,
                                    String item, String amountValue, String admissionNo,
                                    String payDateValue, String error) {
        Receipt receipt = new Receipt();
        receipt.setReceiptNo(receiptNo);
        receipt.setItem(item);
        receipt.setAdmissionNo(admissionNo);
        model.addAttribute("receipt", receipt);
        model.addAttribute("amountValue", amountValue);
        model.addAttribute("payDateValue", payDateValue);
        model.addAttribute("patients", patientService.list(Wrappers.<Patient>lambdaQuery()
                .orderByAsc(Patient::getAdmissionNo)));
        model.addAttribute("cashierUsername", SessionUtils.requireLoginUser(request).getUsername());
        model.addAttribute("activeMenu", ACTIVE_MENU);
        if (error != null) {
            model.addAttribute("error", error);
        }
        return "receipt/form";
    }

    private BigDecimal parseAmount(String value) {
        if (value.isEmpty()) {
            throw new IllegalArgumentException("金额不能为空");
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("金额格式不正确");
        }
    }

    private LocalDate parsePayDate(String value) {
        if (value.isEmpty()) {
            throw new IllegalArgumentException("收费日期不能为空");
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("收费日期格式不正确，请使用 yyyy-MM-dd");
        }
    }

    private String messageOf(RuntimeException ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? "操作失败，请检查输入" : message;
    }

    /**
     * 按患者住院号去重查询，避免同一患者的每条收据重复访问数据库。
     */
    private Map<String, Patient> patientMap(List<Receipt> receipts) {
        Map<String, Patient> patients = new LinkedHashMap<>();
        for (Receipt receipt : receipts) {
            String admissionNo = receipt.getAdmissionNo();
            if (admissionNo == null || patients.containsKey(admissionNo)) {
                continue;
            }
            patients.put(admissionNo, patientService.getById(admissionNo));
        }
        return patients;
    }

    private BigDecimal totalAmount(List<Receipt> receipts) {
        BigDecimal total = BigDecimal.ZERO;
        for (Receipt receipt : receipts) {
            if (receipt.getAmount() != null) {
                total = total.add(receipt.getAmount());
            }
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}

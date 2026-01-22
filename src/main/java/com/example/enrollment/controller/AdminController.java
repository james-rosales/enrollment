package com.example.enrollment.controller;

import com.example.enrollment.entity.Payment;
import com.example.enrollment.entity.Student;
import com.example.enrollment.repository.PaymentRepository;
import com.example.enrollment.repository.StudentRepository;
import com.example.enrollment.service.FinancialService;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Controller
@RequestMapping("/admin") 
public class AdminController {

    private final StudentRepository studentRepository;
    private final PaymentRepository paymentRepository;
    private final JdbcTemplate jdbcTemplate;
    private final FinancialService financialService;

    public AdminController(StudentRepository studentRepository, 
                           PaymentRepository paymentRepository, 
                           JdbcTemplate jdbcTemplate,
                           FinancialService financialService) {
        this.studentRepository = studentRepository;
        this.paymentRepository = paymentRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.financialService = financialService;
    }

    // --- DASHBOARD: Show all records by default ---
    @GetMapping("/dashboard")
    public String dashboard(@RequestParam(value = "keyword", required = false) String keyword, Model model) {
        // Fetch stats so they show up even if no search is active
        long totalEnrollees = studentRepository.count();
        long pendingCount = studentRepository.findAll().stream()
                .filter(s -> "PENDING".equalsIgnoreCase(s.getApplicantStatus()))
                .count();

        List<Student> searchResults;

        // If keyword is null or empty, fetch ALL students
        if (keyword != null && !keyword.trim().isEmpty()) {
            searchResults = studentRepository.findByStudentNumberContainingOrLastNameContainingIgnoreCase(keyword, keyword);
        } else {
            searchResults = studentRepository.findAll(); 
        }

        model.addAttribute("totalEnrollees", totalEnrollees);
        model.addAttribute("pendingCount", pendingCount);
        model.addAttribute("students", searchResults);
        model.addAttribute("keyword", keyword);

        // This refers to the HTML file name in your templates folder
        return "AdminDashboard"; 
    }
    @GetMapping("/cashier")
    public String showCashier(@RequestParam(value = "searchQuery", required = false) String searchQuery,
                              @RequestParam(value = "viewOnly", defaultValue = "false") boolean viewOnly,
                              Model model) {
        model.addAttribute("isReadOnly", false); // Initialize isReadOnly to false

        if (searchQuery != null && !searchQuery.trim().isEmpty()) {
            List<Student> students = studentRepository.findByStudentNumberContainingIgnoreCaseOrFirstNameContainingIgnoreCaseOrLastNameContainingIgnoreCase(
                                        searchQuery.trim(), searchQuery.trim(), searchQuery.trim());
            
            if (!students.isEmpty()) {
                Student student = students.get(0); // Assuming the first result is the intended one for single view
                model.addAttribute("student", student);
                financialService.populateStudentFinancialData(student, model);
            } else {
                model.addAttribute("errorMessage", "No student found with ID or Name: " + searchQuery);
            }
        }
        if (viewOnly) {
            model.addAttribute("isReadOnly", true);
        }
        return "admin_payment";
    }

    @GetMapping("/walkin-payment")
    public String showWalkinPage(
            @RequestParam(value = "successMessage", required = false) String successMessage,
            @RequestParam(value = "errorMessage", required = false) String errorMessage,
            @RequestParam(value = "transactionId", required = false) String transactionId,
            Model model) {
        if (successMessage != null) {
            model.addAttribute("successMessage", successMessage);
            model.addAttribute("transactionId", transactionId);
        }
        if (errorMessage != null) {
            model.addAttribute("errorMessage", errorMessage);
        }
        return "admin_walkin_payment";
    }

    @PostMapping("/process-walkin")
    public String processWalkInPayment(
            @RequestParam("searchQuery") String searchQuery,
            @RequestParam("amount") Double amount,
            @RequestParam(value = "paymentType", defaultValue = "Cash") String paymentType, 
            RedirectAttributes redirectAttributes 
    ) {
        List<Student> students = studentRepository.findByStudentNumberContainingIgnoreCaseOrFirstNameContainingIgnoreCaseOrLastNameContainingIgnoreCase(
                                    searchQuery.trim(), searchQuery.trim(), searchQuery.trim());
        
        if (students.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Error: No student found with ID or Name: " + searchQuery);
            return "redirect:/admin/walkin-payment";
        }
        
        Student student = students.get(0); // Use the first student found
        
        Payment payment = new Payment();
        String transactionId = "WLK-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(); 
        payment.setTransactionId(transactionId);
        payment.setReferenceNumber(student.getStudentNumber());
        payment.setAmount(amount);
        payment.setPaymentMethod(paymentType + " (Walk-in)"); 
        payment.setPaymentDate(new Date());
        payment.setStatus("COMPLETED");
        paymentRepository.save(payment);
        
        if (!"ENROLLED".equals(student.getApplicantStatus())) {
            student.setApplicantStatus("ENROLLED");
            studentRepository.save(student);
        }

        redirectAttributes.addFlashAttribute("successMessage", "Payment successful for " + student.getLastName());
        redirectAttributes.addFlashAttribute("transactionId", transactionId);
        
        return "redirect:/admin/walkin-payment";
    }

    @PostMapping("/remove-subjects-bulk")
    public String removeSubjectsBulk(
            @RequestParam(value = "enlistmentIds", required = false) List<Long> enlistmentIds,
            @RequestParam("studentNumber") String studentNumber) {
        
        if (enlistmentIds != null && !enlistmentIds.isEmpty()) {
            for (Long id : enlistmentIds) {
                jdbcTemplate.update("DELETE FROM student_enlistments WHERE enlistment_id = ?", id);
            }
        }
        return "redirect:/admin/cashier?studentNumber=" + studentNumber;
    }

    @GetMapping("/remove-subject-single")
    public String removeSubjectSingle(
            @RequestParam("enlistmentId") Long enlistmentId,
            @RequestParam("studentNumber") String studentNumber) {
        
        jdbcTemplate.update("DELETE FROM student_enlistments WHERE enlistment_id = ?", enlistmentId);
        return "redirect:/admin/cashier?studentNumber=" + studentNumber;
    }
}
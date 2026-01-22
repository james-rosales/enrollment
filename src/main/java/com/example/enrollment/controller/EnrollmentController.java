package com.example.enrollment.controller;

import com.example.enrollment.entity.Payment;
import com.example.enrollment.entity.Student;
import com.example.enrollment.repository.PaymentRepository;
import com.example.enrollment.repository.StudentRepository;
import com.example.enrollment.service.FileStorageService;
import com.example.enrollment.service.FinancialService;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.support.SessionStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Controller
@SessionAttributes("student")
public class EnrollmentController {

    private final StudentRepository studentRepository;
    private final PaymentRepository paymentRepository;
    private final FileStorageService fileStorageService;
    private final JdbcTemplate jdbcTemplate;
	private FinancialService financialService;

    // Fixed Constructor to include JdbcTemplate
    public EnrollmentController(StudentRepository studentRepository, 
                                PaymentRepository paymentRepository,
                                FileStorageService fileStorageService,
                                JdbcTemplate jdbcTemplate,
                                FinancialService financialService) {
        this.studentRepository = studentRepository;
        this.paymentRepository = paymentRepository;
        this.fileStorageService = fileStorageService;
        this.jdbcTemplate = jdbcTemplate;
        this.financialService = financialService;
    }

    // --- HELPER METHOD: Dynamic Fees & Balance ---
    private void calculateFinancials(Student student, Model model) {
        // Fetch total units from the student_enlistments table you created
        Integer totalUnitsFromDb = jdbcTemplate.queryForObject(
            "SELECT COALESCE(SUM(c.credit_units), 0) FROM student_enlistments se " +
            "JOIN courses c ON se.course_id = c.course_id WHERE se.student_id = ?",
            Integer.class, student.getId());
        
        int totalUnits = (totalUnitsFromDb != null) ? totalUnitsFromDb : 0;
        
        // Calculation logic derived from EAC Curriculum images
        double ratePerUnit = 1500.00;
        double tuitionFee = totalUnits * ratePerUnit;
        double miscItems = 7431.00;
        double otherFees = 18562.00;
        double totalAssessment = tuitionFee + miscItems + otherFees;

        Double paymentsFromDb = paymentRepository.getTotalPaymentsByReferenceNumber(student.getStudentNumber());
        double totalOnlinePayments = (paymentsFromDb != null) ? paymentsFromDb : 0.00;

        double outstandingBalance = totalAssessment - totalOnlinePayments;

        model.addAttribute("totalUnits", totalUnits);
        model.addAttribute("tuitionTotal", tuitionFee);
        model.addAttribute("totalAssessment", totalAssessment);
        model.addAttribute("totalOnlinePayments", totalOnlinePayments);
        model.addAttribute("outstandingBalance", outstandingBalance);
        
        // Get list of currently enrolled subjects for the table display
        List<Map<String, Object>> enlistedSubjects = jdbcTemplate.queryForList(
            "SELECT se.enlistment_id, c.course_code, c.course_title, c.credit_units " +
            "FROM student_enlistments se JOIN courses c ON se.course_id = c.course_id " +
            "WHERE se.student_id = ?", student.getId());
        model.addAttribute("enlistedSubjects", enlistedSubjects);
    }

    @ModelAttribute("student")
    public Student student() {
        return new Student();
    }

    @GetMapping({"/index"})
    public String home() { return "index"; }
    
    @GetMapping("/")
    public String login() { return "login"; }
    
 // EnrollmentController.java

    @GetMapping("/account_status")
    public String showAccountStatus(@RequestParam(value = "studentNumber", required = false) String studentNumber, Model model) {
        if (studentNumber != null && !studentNumber.isEmpty()) {
            Student student = studentRepository.findByStudentNumber(studentNumber.trim());
            if (student != null) {
                model.addAttribute("student", student);
                // This method pulls the synced subjects and balance from SQL
                financialService.populateStudentFinancialData(student, model);
                return "account_status";
            }else {
            	model.addAttribute("errorMessage", "Student ID not found. Please verify your ID number.");
            }
        }
        // FIX: Redirect to login or home if student is not found
		return "account_status";
     
    }

    @GetMapping("/status")
    public String showEnrollmentStatus(@RequestParam(value = "searchRef", required = false) String searchRef, Model model) {
        if (searchRef != null && !searchRef.isEmpty()) {
            Student student = studentRepository.findByStudentNumber(searchRef.trim());
            if (student != null) {
                model.addAttribute("student", student);
                calculateFinancials(student, model); 
                // FIX: Point to the correct file name "account_status"
                return "enrollment_status"; 
            }
        }
        // FIX: Redirect instead of returning raw studentNumber
        return "enrollment_status"; 
    }
    

    @GetMapping("/AdminDashboard")
    public String showAdminDashboard(@RequestParam(value = "id", required = false) String studentId, Model model) {
        if (studentId != null) {
            Student student = studentRepository.findByStudentNumber(studentId.trim());
            if (student != null) {
                model.addAttribute("student", student);
                calculateFinancials(student, model);
                // Populate dropdown using the stored procedure from your SQL file
                model.addAttribute("allCourses", jdbcTemplate.queryForList("SELECT * FROM courses WHERE active_status = 1"));
            }
        }
        return "AdminDashboard";
    }
 // EnrollmentController.java check
    @GetMapping("/admin/enlistment") // Updated to match your admin_payment.html form action
    public String showEnlistment(@RequestParam(value = "studentNumber", required = false) String studentNumber, Model model) {
        if (studentNumber != null) {
            Student student = studentRepository.findByStudentNumber(studentNumber.trim());
            if (student != null) {
                model.addAttribute("student", student);
                // This method MUST be called to provide the ${tuitionTotal} etc. to HTML
                calculateFinancials(student, model); 
                model.addAttribute("allCourses", jdbcTemplate.queryForList("SELECT * FROM courses WHERE active_status = 1"));
            }
        }
        return "admin_payment";
    }
    @PostMapping("/admin/enlist-subject")
    @Transactional
    public String enlistSubject(@RequestParam Long studentId, 
                                @RequestParam Integer courseId, 
                                RedirectAttributes redirectAttributes) {
        
        // 1. Get current total units from the bridge table
        Integer currentUnits = jdbcTemplate.queryForObject(
            "SELECT COALESCE(SUM(c.credit_units), 0) FROM student_enlistments se " +
            "JOIN courses c ON se.course_id = c.course_id WHERE se.student_id = ?",
            Integer.class, studentId);

        // 2. Get units of the specific course being added
        Integer newCourseUnits = jdbcTemplate.queryForObject(
            "SELECT credit_units FROM courses WHERE course_id = ?", 
            Integer.class, courseId);

        // 3. Validation: Max 24 Units
        if ((currentUnits != null ? currentUnits : 0) + (newCourseUnits != null ? newCourseUnits : 0) > 24) {
            redirectAttributes.addFlashAttribute("errorMessage", "Cannot add subject: Student has reached the 24-unit maximum limit.");
            Student student = studentRepository.findById(studentId).orElse(null);
            // Corrected redirect to stay on the cashier/payment page
            return "redirect:/admin/cashier?studentNumber=" + (student != null ? student.getStudentNumber() : "");
        }

        // 4. Save to Database if limit is not exceeded
        jdbcTemplate.update("INSERT INTO student_enlistments (student_id, course_id) VALUES (?, ?)", studentId, courseId);
        
        Student student = studentRepository.findById(studentId).orElse(null);
        // Corrected redirect to keep the current student view active
        return "redirect:/admin/cashier?studentNumber=" + (student != null ? student.getStudentNumber() : "");
    }

    @PostMapping("/admin/remove-subject")
    public String removeSubject(@RequestParam Integer enlistmentId, @RequestParam String studentNumber) {
        jdbcTemplate.update("DELETE FROM student_enlistments WHERE enlistment_id = ?", enlistmentId);
        return "redirect:/admin/cashier?studentNumber=" + studentNumber;
    }

    // Re-added your original mappings to ensure they are inside the class body
    @GetMapping("/enroll")
    public String startEnrollment(SessionStatus status) {
        status.setComplete(); 
        return "redirect:/personal-information";
    }

    @GetMapping("/personal-information")
    public String showStep1() { return "personal-information"; }

    @PostMapping("/submit-enrollment")
    public String submitEnrollment(@ModelAttribute("student") Student student, SessionStatus status) {
        student.setApplicantStatus("PENDING");
        studentRepository.save(student);
        status.setComplete();
        return "redirect:/success?ref=" + student.getStudentNumber();
    }
    
    @GetMapping("/success")
    public String showSuccess(@RequestParam("ref") String referenceNumber, Model model) {
        model.addAttribute("refNo", referenceNumber);
        return "success";
    }
}
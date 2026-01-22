package com.example.enrollment.service;

import com.example.enrollment.entity.Student;
import com.example.enrollment.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.ui.Model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class FinancialService {

    private static final Logger logger = LoggerFactory.getLogger(FinancialService.class);

    private final JdbcTemplate jdbcTemplate;
    private final PaymentRepository paymentRepository;

    public FinancialService(JdbcTemplate jdbcTemplate, PaymentRepository paymentRepository) {
        this.jdbcTemplate = jdbcTemplate;
        this.paymentRepository = paymentRepository;
    }

    public void populateStudentFinancialData(Student student, Model model) {
        logger.info("Populating financial data for student: {}", student.getStudentNumber());

        if (student == null || student.getId() == null) {
            logger.error("Student or Student ID is null in populateStudentFinancialData. Cannot proceed.");
            // Add empty attributes to avoid Thymeleaf errors
            model.addAttribute("totalUnits", 0);
            model.addAttribute("tuitionTotal", 0.0);
            model.addAttribute("totalAssessment", 0.0);
            model.addAttribute("totalOnlinePayments", 0.0);
            model.addAttribute("outstandingBalance", 0.0);
            model.addAttribute("enlistedSubjects", new ArrayList<>());
            model.addAttribute("allCourses", new ArrayList<>());
            model.addAttribute("downpaymentAmount", 0.0);
            model.addAttribute("downpaymentStatus", "UNPAID");
            model.addAttribute("installments", new ArrayList<>());
            return;
        }

        // 1. Fetch total units from database
        Integer totalUnitsFromDb = 0;
        try {
            totalUnitsFromDb = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(c.credit_units), 0) FROM student_enlistments se " +
                "JOIN courses c ON se.course_id = c.course_id WHERE se.student_id = ?",
                Integer.class, student.getId());
            logger.debug("Total units from DB: {}", totalUnitsFromDb);
        } catch (Exception e) {
            logger.error("Error fetching total units for student ID {}: {}", student.getId(), e.getMessage());
        }
        
        int totalUnits = (totalUnitsFromDb != null) ? totalUnitsFromDb : 0;
        
        // 2. Fees Calculation
        double ratePerUnit = 1500.00;
        double tuitionFee = totalUnits * ratePerUnit;
        logger.debug("Tuition Fee: {}", tuitionFee);

        double miscTotal = 7431.00;
        double otherFeesTotal = 18562.00;
        logger.debug("Miscellaneous Total: {}, Other Fees Total: {}", miscTotal, otherFeesTotal);

        // 3. Total Assessment
        double totalAssessment = tuitionFee + miscTotal + otherFeesTotal;
        logger.debug("Total Assessment: {}", totalAssessment);

        // 4. Get Payments
        Double paymentsFromDb = 0.0;
        try {
            paymentsFromDb = paymentRepository.getTotalPaymentsByReferenceNumber(student.getStudentNumber());
            logger.debug("Total payments from DB for reference {}: {}", student.getStudentNumber(), paymentsFromDb);
        } catch (Exception e) {
            logger.error("Error fetching total payments for student reference {}: {}", student.getStudentNumber(), e.getMessage());
        }
        
        double totalPaid = (paymentsFromDb != null) ? paymentsFromDb : 0.00;
        double outstandingBalance = totalAssessment - totalPaid;
        logger.debug("Total Paid: {}, Outstanding Balance: {}", totalPaid, outstandingBalance);

        // 5. PAYMENT DETAILS LOGIC - UPDATED TO 2026
        double downpaymentFixed = 3000.00;
        double remainingForInstallments = totalAssessment - downpaymentFixed;
        
        List<Map<String, Object>> installmentSchedule = new ArrayList<>();
        double installmentAmount = (remainingForInstallments > 0) ? (remainingForInstallments / 8) : 0;
        logger.debug("Installment Amount: {}", installmentAmount);

        // Updated dates for 2026 academic calendar
        String[] dueDates = {
            "Aug. 30, 2026", "Sep. 15, 2026", "Sep. 30, 2026", "Oct. 15, 2026", 
            "Oct. 30, 2026", "Nov. 15, 2026", "Nov. 30, 2026", "Dec. 10, 2026"
        };
        String[] labels = {
            "1st Installment", "2nd Installment", "3rd Installment", "4th Installment",
            "5th Installment", "6th Installment", "7th Installment", "8th Installment"
        };

        for (int i = 0; i < 8; i++) {
            Map<String, Object> installment = new HashMap<>();
            installment.put("label", labels[i]);
            installment.put("dueDate", dueDates[i]);
            installment.put("amount", installmentAmount);
            
            double threshold = downpaymentFixed + (installmentAmount * (i + 1));
            installment.put("status", totalPaid >= threshold ? "PAID" : "UNPAID");
            installmentSchedule.add(installment);
            logger.debug("Installment {}: Label={}, DueDate={}, Amount={}, Status={}", i + 1, labels[i], dueDates[i], installmentAmount, installment.get("status"));
        }

        // 6. Populate Model
        model.addAttribute("totalUnits", totalUnits);
        model.addAttribute("tuitionTotal", tuitionFee);
        model.addAttribute("totalAssessment", totalAssessment);
        model.addAttribute("totalOnlinePayments", totalPaid);
        model.addAttribute("outstandingBalance", outstandingBalance);

        model.addAttribute("downpaymentAmount", downpaymentFixed);
        model.addAttribute("downpaymentStatus", totalPaid >= downpaymentFixed ? "PAID" : "UNPAID");
        model.addAttribute("installments", installmentSchedule);

        // 7. Enlisted Subjects
        List<Map<String, Object>> enlistedSubjects = new ArrayList<>();
        try {
            enlistedSubjects = jdbcTemplate.queryForList(
                "SELECT se.enlistment_id, c.course_code, c.course_title, c.credit_units " +
                "FROM student_enlistments se JOIN courses c ON se.course_id = c.course_id " +
                "WHERE se.student_id = ?", student.getId());
            logger.debug("Enlisted Subjects for student ID {}: {}", student.getId(), enlistedSubjects.size());
        } catch (Exception e) {
            logger.error("Error fetching enlisted subjects for student ID {}: {}", student.getId(), e.getMessage());
        }
        
        model.addAttribute("enlistedSubjects", enlistedSubjects);
        
        List<Map<String, Object>> allCourses = new ArrayList<>();
        try {
            allCourses = jdbcTemplate.queryForList("SELECT * FROM courses WHERE active_status = 1");
            logger.debug("All active courses fetched: {}", allCourses.size());
        } catch (Exception e) {
            logger.error("Error fetching all active courses: {}", e.getMessage());
        }
        model.addAttribute("allCourses", allCourses);

        logger.info("Finished populating financial data for student: {}", student.getStudentNumber());
    }
}
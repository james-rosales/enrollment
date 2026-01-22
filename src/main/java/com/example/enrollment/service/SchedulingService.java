package com.example.enrollment.service;

import java.time.LocalTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.example.enrollment.entity.ClassSchedule;
import com.example.enrollment.entity.ClassSection;
import com.example.enrollment.entity.Faculty;
import com.example.enrollment.entity.Room;
import com.example.enrollment.repository.ClassScheduleRepository;
import com.example.enrollment.repository.ClassSectionRepository;

import jakarta.persistence.EntityNotFoundException;
import jakarta.transaction.Transactional;

@Service
public class SchedulingService {

    @Autowired
    private ClassScheduleRepository scheduleRepository;

    @Autowired
    private ClassSectionRepository sectionRepository;

    /**
     * Attempts to save a new schedule assignment while checking for conflicts.
     * Logic based on sp_SaveScheduleAssignmentEnhanced
     */
    @Transactional
    public ClassSchedule createAssignment(Integer sectionId, Integer roomId, Integer facultyId, 
                                          Integer dayOfWeek, LocalTime start, LocalTime end) {
        
        // 1. Validate Room Availability
        List<ClassSchedule> roomSchedules = scheduleRepository.findByRoom_RoomIdAndDayOfWeek(roomId, dayOfWeek);
        for (ClassSchedule existing : roomSchedules) {
            if (isOverlapping(start, end, existing.getStartTime(), existing.getEndTime())) {
                throw new IllegalStateException("Room Conflict: This room is already occupied during this time.");
            }
        }

        // 2. Validate Faculty Availability
        List<ClassSchedule> facultySchedules = scheduleRepository.findByFaculty_FacultyIdAndDayOfWeek(facultyId, dayOfWeek);
        for (ClassSchedule existing : facultySchedules) {
            if (isOverlapping(start, end, existing.getStartTime(), existing.getEndTime())) {
                throw new IllegalStateException("Faculty Conflict: This instructor is already teaching another class.");
            }
        }

        // 3. Update Class Section Status
        ClassSection section = sectionRepository.findById(sectionId)
                .orElseThrow(() -> new EntityNotFoundException("Section not found"));
        
        section.setSectionStatus("Scheduled"); // Logic from sp_SaveScheduleAssignment
        
        // Assign faculty to section if not already assigned
        if (section.getFaculty() == null) {
            section.setFaculty(new Faculty()); // Simplified for example
        }
        sectionRepository.save(section);

        // 4. Save the new Schedule entry
        ClassSchedule newSchedule = new ClassSchedule();
        newSchedule.setSection(section);
        newSchedule.setRoom(new Room());
        newSchedule.setFaculty(new Faculty());
        newSchedule.setDayOfWeek(dayOfWeek);
        newSchedule.setStartTime(start);
        newSchedule.setEndTime(end);
        newSchedule.setScheduleType("Lecture");

        return scheduleRepository.save(newSchedule);
    }

    /**
     * Helper method to detect time overlaps
     */
    private boolean isOverlapping(LocalTime start1, LocalTime end1, LocalTime start2, LocalTime end2) {
        return start1.isBefore(end2) && start2.isBefore(end1);
    }
}

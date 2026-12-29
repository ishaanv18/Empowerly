package com.empowerly.service;

import com.empowerly.model.User;
import com.empowerly.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class UserService {

        private final UserRepository userRepository;
        private final AttendanceRepository attendanceRepository;
        private final LeaveRepository leaveRepository;
        private final PayrollEntryRepository payrollEntryRepository;
        private final AttendanceCorrectionRepository attendanceCorrectionRepository;
        private final PayslipRepository payslipRepository;
        private final NotificationRepository notificationRepository;
        private final SalaryStructureRepository salaryStructureRepository;
        private final PerformanceReviewRepository performanceReviewRepository;
        private final MeetingParticipantRepository meetingParticipantRepository;
        private final MeetingRepository meetingRepository;
        private final MessageRepository messageRepository;
        private final ConversationRepository conversationRepository;
        private final LeaveBalanceRepository leaveBalanceRepository;
        private final OTPRepository otpRepository;
        private final OfferLetterRepository offerLetterRepository;
        private final AppointmentLetterRepository appointmentLetterRepository;
        private final AuditLogService auditLogService;

        @Transactional
        public User createUser(User user) {
                user.setCreatedAt(LocalDateTime.now());
                user.setUpdatedAt(LocalDateTime.now());
                User savedUser = userRepository.save(user);

                auditLogService.logAction(
                                "SYSTEM", // Or the admin ID if available
                                "CREATE",
                                "USER",
                                savedUser.getId(),
                                "User created: " + savedUser.getEmail(),
                                java.util.Map.of("email", savedUser.getEmail(), "role", savedUser.getRole().toString()),
                                null,
                                null);

                return savedUser;
        }

        @Transactional
        public User changeRole(String userId, User.Role role, String adminId) {
                // Stops an admin from locking the company out by demoting the last admin: themselves.
                if (userId.equals(adminId)) {
                        throw new RuntimeException("You can't change your own role");
                }
                User user = userRepository.findById(userId)
                                .orElseThrow(() -> new RuntimeException("User not found"));
                // Verifying the email sets the role, so a change made before that would be lost.
                if (!user.isVerified()) {
                        throw new RuntimeException("This person hasn't confirmed their email yet");
                }
                User.Role previous = user.getRole();
                user.setRole(role);
                user.setUpdatedAt(LocalDateTime.now());
                User saved = userRepository.save(user);

                auditLogService.logAction(
                                adminId,
                                "UPDATE",
                                "USER",
                                saved.getId(),
                                "Role changed for " + saved.getEmail() + ": " + previous + " to " + role,
                                java.util.Map.of("email", saved.getEmail(), "from", String.valueOf(previous), "to",
                                                role.toString()),
                                null,
                                null);

                return saved;
        }

        /** A blank manager clears it. Loops are refused, so two people can never approve each other's requests. */
        @Transactional
        public User setManager(String userId, String managerId, String staffId) {
                User user = userRepository.findById(userId)
                                .orElseThrow(() -> new RuntimeException("User not found"));
                User manager = null;
                if (managerId != null && !managerId.isBlank()) {
                        manager = userRepository.findById(managerId)
                                        .orElseThrow(() -> new RuntimeException("Manager not found"));
                        if (!manager.isVerified()) {
                                throw new RuntimeException("That manager hasn't confirmed their email yet");
                        }
                        java.util.Set<String> seen = new java.util.HashSet<>();
                        for (User up = manager; up != null && seen.add(up.getId()); up = up.getManagerId() == null ? null
                                        : userRepository.findById(up.getManagerId()).orElse(null)) {
                                if (up.getId().equals(userId)) {
                                        throw new RuntimeException(up == manager ? "Nobody can be their own manager"
                                                        : manager.getName() + " already reports to " + user.getName());
                                }
                        }
                }
                user.setManagerId(manager == null ? null : manager.getId());
                user.setUpdatedAt(LocalDateTime.now());
                User saved = userRepository.save(user);

                auditLogService.logAction(
                                staffId,
                                "UPDATE",
                                "USER",
                                saved.getId(),
                                "Manager of " + saved.getEmail() + ": " + (manager == null ? "none" : manager.getEmail()),
                                java.util.Map.of("email", saved.getEmail(), "manager",
                                                manager == null ? "none" : manager.getEmail()),
                                null,
                                null);

                return saved;
        }

        @Transactional
        public User updateUser(String userId, User userDetails) {
                User user = userRepository.findById(userId)
                                .orElseThrow(() -> new RuntimeException("User not found"));

                user.setName(userDetails.getName());
                user.setDepartment(userDetails.getDepartment());
                user.setRole(userDetails.getRole());
                user.setUpdatedAt(LocalDateTime.now());

                User updatedUser = userRepository.save(user);

                auditLogService.logAction(
                                "SYSTEM", // Or the admin ID if available
                                "UPDATE",
                                "USER",
                                updatedUser.getId(),
                                "User updated: " + updatedUser.getEmail(),
                                java.util.Map.of("email", updatedUser.getEmail(), "changes", "Profile updated"),
                                null,
                                null);

                return updatedUser;
        }

        @Transactional
        public void deleteUserAndAllData(String userId) {
                // Verify user exists
                User user = userRepository.findById(userId)
                                .orElseThrow(() -> new RuntimeException("User not found"));

                // Their team goes back to having no manager
                userRepository.findByManagerId(userId).forEach(member -> {
                        member.setManagerId(null);
                        userRepository.save(member);
                });

                // ==================== MEETING DATA ====================
                // Delete meeting participations where user is a participant
                meetingParticipantRepository.findByUserId(userId)
                                .forEach(meetingParticipantRepository::delete);

                // Delete meetings hosted by this user
                meetingRepository.findByHostId(userId)
                                .forEach(meetingRepository::delete);

                // ==================== CHAT DATA ====================
                // Find and delete all conversations involving this user
                conversationRepository.findByParticipantIdsContainingOrderByLastMessageTimeDesc(userId)
                                .forEach(conversation -> {
                                        // Delete all messages in the conversation
                                        messageRepository.deleteByConversationId(conversation.getId());
                                        // Delete the conversation itself
                                        conversationRepository.delete(conversation);
                                });

                // ==================== LEAVE DATA ====================
                // Delete leave balance for all years
                leaveBalanceRepository.findAll().stream()
                                .filter(lb -> lb.getUser().getId().equals(userId))
                                .forEach(leaveBalanceRepository::delete);

                // Delete all leave requests (Leave uses 'employee' field)
                leaveRepository.findByEmployee(user).forEach(leaveRepository::delete);

                // ==================== ATTENDANCE DATA ====================
                // Delete all attendance records (Attendance uses 'user' field)
                attendanceRepository.findByUser(user).forEach(attendanceRepository::delete);

                attendanceCorrectionRepository.deleteByUserId(userId);
                notificationRepository.deleteByUserId(userId);

                // ==================== PAYROLL DATA ====================
                // Delete all payroll entries (uses employeeId string)
                payrollEntryRepository.findByEmployeeId(userId)
                                .forEach(payrollEntryRepository::delete);

                // Delete all payslips (uses employeeId string)
                payslipRepository.findByEmployeeIdOrderByYearDescMonthDesc(userId)
                                .forEach(payslipRepository::delete);

                // Delete salary structures (uses employeeId string)
                salaryStructureRepository.findByEmployeeId(userId)
                                .forEach(salaryStructureRepository::delete);

                // ==================== PERFORMANCE REVIEW DATA ====================
                // Delete all performance reviews (uses employeeId string)
                performanceReviewRepository.findByEmployeeId(userId)
                                .forEach(performanceReviewRepository::delete);

                // ==================== HR DOCUMENTS ====================
                // Delete offer letters by employee name (since repository uses name-based
                // search)
                offerLetterRepository.findByEmployeeNameContainingIgnoreCase(user.getName())
                                .forEach(offerLetterRepository::delete);

                // Delete appointment letters by employee name
                appointmentLetterRepository.findByEmployeeNameContainingIgnoreCase(user.getName())
                                .forEach(appointmentLetterRepository::delete);

                // ==================== AUTHENTICATION DATA ====================
                // Delete OTP records for this user's email
                otpRepository.findByEmail(user.getEmail())
                                .ifPresent(otpRepository::delete);

                // ==================== FINALLY DELETE USER ====================
                // Delete the user record itself
                userRepository.delete(user);

                auditLogService.logAction(
                                "SYSTEM", // Or the admin ID who initiated deletion
                                "DELETE",
                                "USER",
                                userId,
                                "User deleted and all data purged: " + user.getEmail(),
                                java.util.Map.of("email", user.getEmail(), "name", user.getName()),
                                null,
                                null);
        }
}

package com.empowerly.service;

import com.empowerly.dto.*;
import com.empowerly.model.PerformanceReview;
import com.empowerly.model.ReviewCycle;
import com.empowerly.model.User;
import com.empowerly.repository.PerformanceReviewRepository;
import com.empowerly.repository.ReviewCycleRepository;
import com.empowerly.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PerformanceReviewService {

    private final ReviewCycleRepository reviewCycleRepository;
    private final PerformanceReviewRepository performanceReviewRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;

    // ==================== CYCLE MANAGEMENT (HR ONLY) ====================

    public ReviewCycleResponse createCycle(CreateReviewCycleRequest request, String hrUserId) {
        // Determine scope
        ReviewCycle.TargetScope scope = "SPECIFIC".equalsIgnoreCase(request.getTargetScope())
                ? ReviewCycle.TargetScope.SPECIFIC
                : ReviewCycle.TargetScope.ALL;

        ReviewCycle cycle = new ReviewCycle(
                request.getName(),
                request.getStartDate(),
                request.getEndDate(),
                hrUserId);
        cycle.setTargetScope(scope);

        // Determine which employees get a review record
        List<User> targetUsers;
        if (scope == ReviewCycle.TargetScope.SPECIFIC
                && request.getTargetEmployeeIds() != null
                && !request.getTargetEmployeeIds().isEmpty()) {
            cycle.setTargetEmployeeIds(request.getTargetEmployeeIds());
            targetUsers = userRepository.findAllById(request.getTargetEmployeeIds());
        } else {
            targetUsers = userRepository.findAll();
        }

        cycle = reviewCycleRepository.save(cycle);

        // Create pending reviews only for the target employees
        for (User user : targetUsers) {
            PerformanceReview review = new PerformanceReview();
            review.setEmployeeId(user.getId());
            review.setCycleId(cycle.getId());
            review.setStatus(PerformanceReview.ReviewStatus.PENDING);
            review.setCreatedAt(LocalDateTime.now());
            performanceReviewRepository.save(review);
        }

        auditLogService.logAction(
                hrUserId,
                "CYCLE_CREATE",
                "REVIEW_CYCLE",
                cycle.getId(),
                "Performance review cycle created: " + cycle.getName() + " (scope: " + scope + ", employees: " + targetUsers.size() + ")",
                Map.of("startDate", cycle.getStartDate().toString(), "endDate", cycle.getEndDate().toString(), "scope", scope.toString()),
                null,
                null);

        return convertCycleToResponse(cycle);
    }

    public List<ReviewCycleResponse> getAllCycles() {
        return convertCyclesToResponses(reviewCycleRepository.findAllByOrderByCreatedAtDesc());
    }

    public ReviewCycleResponse publishCycle(String cycleId) {
        ReviewCycle cycle = reviewCycleRepository.findById(cycleId)
                .orElseThrow(() -> new RuntimeException("Cycle not found"));
        cycle.setStatus(ReviewCycle.CycleStatus.ACTIVE);
        cycle = reviewCycleRepository.save(cycle);

        auditLogService.logAction(
                "HR", // Assuming HR context
                "CYCLE_PUBLISH",
                "REVIEW_CYCLE",
                cycle.getId(),
                "Performance review cycle published: " + cycle.getName(),
                null,
                null,
                null);

        return convertCycleToResponse(cycle);
    }

    public ReviewCycleResponse closeCycle(String cycleId) {
        ReviewCycle cycle = reviewCycleRepository.findById(cycleId)
                .orElseThrow(() -> new RuntimeException("Cycle not found"));
        cycle.setStatus(ReviewCycle.CycleStatus.CLOSED);
        cycle = reviewCycleRepository.save(cycle);

        auditLogService.logAction(
                "HR",
                "CYCLE_CLOSE",
                "REVIEW_CYCLE",
                cycle.getId(),
                "Performance review cycle closed: " + cycle.getName(),
                null,
                null,
                null);

        return convertCycleToResponse(cycle);
    }

    public ReviewCycleResponse reopenCycle(String cycleId, LocalDateTime newEndDate) {
        ReviewCycle cycle = reviewCycleRepository.findById(cycleId)
                .orElseThrow(() -> new RuntimeException("Cycle not found"));

        if (cycle.getStatus() != ReviewCycle.CycleStatus.CLOSED) {
            throw new RuntimeException("Only CLOSED cycles can be reopened");
        }

        cycle.setStatus(ReviewCycle.CycleStatus.ACTIVE);
        cycle.setEndDate(newEndDate);
        cycle = reviewCycleRepository.save(cycle);

        auditLogService.logAction(
                "HR",
                "CYCLE_REOPEN",
                "REVIEW_CYCLE",
                cycle.getId(),
                "Performance review cycle reopened: " + cycle.getName(),
                Map.of("newEndDate", newEndDate.toString()),
                null,
                null);

        return convertCycleToResponse(cycle);
    }

    public ReviewCycleResponse extendDeadline(String cycleId, Integer minutes) {
        ReviewCycle cycle = reviewCycleRepository.findById(cycleId)
                .orElseThrow(() -> new RuntimeException("Cycle not found"));

        // Default to 30 minutes if not specified
        int extensionMinutes = (minutes != null && minutes > 0) ? minutes : 30;

        // Extend the end date by the specified minutes
        cycle.setEndDate(cycle.getEndDate().plusMinutes(extensionMinutes));
        cycle = reviewCycleRepository.save(cycle);

        auditLogService.logAction(
                "HR",
                "CYCLE_EXTEND",
                "REVIEW_CYCLE",
                cycle.getId(),
                "Deadline extended for cycle: " + cycle.getName(),
                Map.of("minutes", extensionMinutes, "newEndDate", cycle.getEndDate().toString()),
                null,
                null);

        return convertCycleToResponse(cycle);
    }

    public void deleteCycle(String cycleId) {
        // Check if cycle exists
        ReviewCycle cycle = reviewCycleRepository.findById(cycleId)
                .orElseThrow(() -> new RuntimeException("Cycle not found"));

        // Delete all reviews associated with this cycle
        List<PerformanceReview> reviews = performanceReviewRepository.findByCycleId(cycleId);
        performanceReviewRepository.deleteAll(reviews);

        // Delete the cycle
        reviewCycleRepository.delete(cycle);
    }

    public int fixCorruptedEmployeeIds() {
        List<PerformanceReview> allReviews = performanceReviewRepository.findAll();
        int fixedCount = 0;

        for (PerformanceReview review : allReviews) {
            String employeeId = review.getEmployeeId();

            // Check if employeeId contains "User(" which indicates it's corrupted
            if (employeeId != null && employeeId.contains("User(")) {
                // Extract the actual ID from the User object string
                // Format: "User(id=69329ca691fb131be0bd7b40, name=..."
                int idStart = employeeId.indexOf("id=") + 3;
                int idEnd = employeeId.indexOf(",", idStart);

                if (idStart > 2 && idEnd > idStart) {
                    String actualId = employeeId.substring(idStart, idEnd);
                    review.setEmployeeId(actualId);
                    performanceReviewRepository.save(review);
                    fixedCount++;
                }
            }
        }

        return fixedCount;
    }

    public int removeDuplicateReviews() {
        List<PerformanceReview> allReviews = performanceReviewRepository.findAll();
        Map<String, List<PerformanceReview>> reviewsByEmployeeAndCycle = new HashMap<>();

        // Group reviews by employeeId + cycleId
        for (PerformanceReview review : allReviews) {
            String key = review.getEmployeeId() + "_" + review.getCycleId();
            reviewsByEmployeeAndCycle.computeIfAbsent(key, k -> new ArrayList<>()).add(review);
        }

        int deletedCount = 0;

        // For each group, keep only the best review and delete the rest
        for (List<PerformanceReview> reviews : reviewsByEmployeeAndCycle.values()) {
            if (reviews.size() > 1) {
                // Sort by priority: SUBMITTED > REVIEWED > APPROVED > PENDING
                reviews.sort((r1, r2) -> {
                    int priority1 = getStatusPriority(r1.getStatus());
                    int priority2 = getStatusPriority(r2.getStatus());
                    return Integer.compare(priority2, priority1); // Higher priority first
                });

                // Keep the first one (highest priority), delete the rest
                for (int i = 1; i < reviews.size(); i++) {
                    performanceReviewRepository.delete(reviews.get(i));
                    deletedCount++;
                }
            }
        }

        return deletedCount;
    }

    private int getStatusPriority(PerformanceReview.ReviewStatus status) {
        switch (status) {
            case APPROVED:
                return 5;
            case REVIEWED:
                return 4;
            case SUBMITTED:
                return 3;
            case REJECTED:
                return 2;
            case PENDING:
                return 1;
            default:
                return 0;
        }
    }

    // ==================== EMPLOYEE SELF-ASSESSMENT ====================

    public PerformanceReviewResponse submitSelfAssessment(EmployeeSelfAssessmentRequest request, String employeeId) {
        // Check if the cycle is still active and within deadline
        ReviewCycle cycle = reviewCycleRepository.findById(request.getCycleId())
                .orElseThrow(() -> new RuntimeException("Review cycle not found"));

        if (cycle.getStatus() != ReviewCycle.CycleStatus.ACTIVE) {
            throw new RuntimeException("This review cycle is not active. Cannot submit reviews.");
        }

        if (LocalDateTime.now().isAfter(cycle.getEndDate())) {
            throw new RuntimeException(
                    "The deadline for this review cycle has passed. You can no longer submit your review.");
        }

        // Find existing review or create new one
        PerformanceReview review = performanceReviewRepository
                .findByEmployeeIdAndCycleId(employeeId, request.getCycleId())
                .orElseGet(() -> {
                    // Create new review if it doesn't exist
                    PerformanceReview newReview = new PerformanceReview();
                    newReview.setEmployeeId(employeeId);
                    newReview.setCycleId(request.getCycleId());
                    newReview.setStatus(PerformanceReview.ReviewStatus.PENDING);
                    newReview.setCreatedAt(LocalDateTime.now());
                    return newReview;
                });

        if (review.getStatus() != PerformanceReview.ReviewStatus.PENDING) {
            throw new RuntimeException("Review already submitted");
        }

        review.setEmployeeRatings(request.getRatings());
        review.setEmployeeComment(request.getComment());
        review.setAchievements(request.getAchievements());
        review.setChallenges(request.getChallenges());
        review.setGoals(request.getGoals());
        review.setStatus(PerformanceReview.ReviewStatus.SUBMITTED);
        review.setSubmittedAt(LocalDateTime.now());

        review = performanceReviewRepository.save(review);

        auditLogService.logAction(
                employeeId,
                "REVIEW_SUBMIT",
                "PERFORMANCE_REVIEW",
                review.getId(),
                "Self-assessment submitted",
                Map.of("cycleId", request.getCycleId()),
                null,
                null);

        return convertReviewToResponse(review);
    }

    public PerformanceReviewResponse getMyReview(String employeeId, String cycleId) {
        return performanceReviewRepository
                .findByEmployeeIdAndCycleId(employeeId, cycleId)
                .map(this::convertReviewToResponse)
                .orElse(null);
    }

    // ==================== HR EVALUATION ====================

    public List<PerformanceReviewResponse> getReviewsByCycle(String cycleId) {
        return convertReviewsToResponses(performanceReviewRepository.findByCycleId(cycleId));
    }

    public PerformanceReviewResponse evaluateReview(String reviewId, HRReviewRequest request) {
        PerformanceReview review = performanceReviewRepository.findById(reviewId)
                .orElseThrow(() -> new RuntimeException("Review not found"));

        // Allow HR to evaluate both SUBMITTED and PENDING reviews
        // If PENDING (user hasn't submitted), employee ratings will be null/empty

        // If employee hasn't submitted, initialize empty ratings (will be treated as
        // zeros)
        if (review.getEmployeeRatings() == null || review.getEmployeeRatings().isEmpty()) {
            // Create empty map for employee ratings (defaults to 0)
            review.setEmployeeRatings(new java.util.HashMap<>());
        }

        review.setHrRatings(request.getHrRatings());
        review.setHrComment(request.getHrComment());
        review.setStatus(PerformanceReview.ReviewStatus.REVIEWED);
        review.setReviewedAt(LocalDateTime.now());

        // Calculate final score (employee ratings will be 0 if not submitted)
        review.setFinalScore(calculateFinalScore(review.getEmployeeRatings(), review.getHrRatings()));

        review = performanceReviewRepository.save(review);

        auditLogService.logAction(
                "HR",
                "REVIEW_EVALUATE",
                "PERFORMANCE_REVIEW",
                review.getId(),
                "Performance review evaluated for employee ID: " + review.getEmployeeId(),
                Map.of("finalScore", review.getFinalScore()),
                null,
                null);

        return convertReviewToResponse(review);
    }

    public PerformanceReviewResponse approveReview(String reviewId) {
        PerformanceReview review = performanceReviewRepository.findById(reviewId)
                .orElseThrow(() -> new RuntimeException("Review not found"));

        if (review.getStatus() != PerformanceReview.ReviewStatus.REVIEWED) {
            throw new RuntimeException("Review not evaluated yet");
        }

        review.setStatus(PerformanceReview.ReviewStatus.APPROVED);
        review = performanceReviewRepository.save(review);

        auditLogService.logAction(
                "HR",
                "REVIEW_APPROVE",
                "PERFORMANCE_REVIEW",
                review.getId(),
                "Performance review approved for employee ID: " + review.getEmployeeId(),
                null,
                null,
                null);

        return convertReviewToResponse(review);
    }

    public PerformanceReviewResponse rejectReview(String reviewId) {
        PerformanceReview review = performanceReviewRepository.findById(reviewId)
                .orElseThrow(() -> new RuntimeException("Review not found"));

        review.setStatus(PerformanceReview.ReviewStatus.REJECTED);
        review = performanceReviewRepository.save(review);

        auditLogService.logAction(
                "HR",
                "REVIEW_REJECT",
                "PERFORMANCE_REVIEW",
                review.getId(),
                "Performance review rejected for employee ID: " + review.getEmployeeId(),
                null,
                null,
                null);

        return convertReviewToResponse(review);
    }

    // ==================== ADMIN ====================

    public List<PerformanceReviewResponse> getAllReviews() {
        return convertReviewsToResponses(performanceReviewRepository.findAll());
    }

    // ==================== HELPER METHODS ====================

    private Double calculateFinalScore(Map<String, Integer> employeeRatings, Map<String, Integer> hrRatings) {
        if (employeeRatings == null || hrRatings == null) {
            return null;
        }

        // Calculate average of employee ratings
        double employeeAvg = employeeRatings.values().stream()
                .mapToInt(Integer::intValue)
                .average()
                .orElse(0.0);

        // Calculate average of HR ratings
        double hrAvg = hrRatings.values().stream()
                .mapToInt(Integer::intValue)
                .average()
                .orElse(0.0);

        // Weighted formula: 40% employee, 60% HR
        return (employeeAvg * 0.4) + (hrAvg * 0.6);
    }

    private ReviewCycleResponse convertCycleToResponse(ReviewCycle cycle) {
        return convertCyclesToResponses(List.of(cycle)).get(0);
    }

    /** One lookup for the names and one for the counts, however many cycles there are. */
    private List<ReviewCycleResponse> convertCyclesToResponses(List<ReviewCycle> cycles) {
        if (cycles.isEmpty()) {
            return List.of();
        }
        Map<String, User> people = userRepository.byId(cycles.stream().map(ReviewCycle::getCreatedBy).toList());
        Map<String, List<PerformanceReview>> reviews = performanceReviewRepository
                .findStatusesByCycleIdIn(cycles.stream().map(ReviewCycle::getId).toList()).stream()
                .collect(Collectors.groupingBy(PerformanceReview::getCycleId));
        return cycles.stream()
                .map(c -> convertCycleToResponse(c, reviews.getOrDefault(c.getId(), List.of()), people))
                .toList();
    }

    private static int count(List<PerformanceReview> reviews, PerformanceReview.ReviewStatus status) {
        return (int) reviews.stream().filter(r -> r.getStatus() == status).count();
    }

    private static ReviewCycleResponse convertCycleToResponse(ReviewCycle cycle, List<PerformanceReview> reviews,
            Map<String, User> people) {
        ReviewCycleResponse response = new ReviewCycleResponse();
        response.setId(cycle.getId());
        response.setName(cycle.getName());
        response.setStartDate(cycle.getStartDate());
        response.setEndDate(cycle.getEndDate());
        response.setStatus(cycle.getStatus().toString());
        response.setCreatedBy(cycle.getCreatedBy());
        response.setCreatedAt(cycle.getCreatedAt());

        // Get creator name
        Optional.ofNullable(people.get(cycle.getCreatedBy())).ifPresent(user -> response.setCreatedByName(user.getName()));

        // Get statistics
        response.setTotalReviews(reviews.size());
        response.setSubmittedReviews(count(reviews, PerformanceReview.ReviewStatus.SUBMITTED));
        response.setApprovedReviews(count(reviews, PerformanceReview.ReviewStatus.APPROVED));

        return response;
    }

    private PerformanceReviewResponse convertReviewToResponse(PerformanceReview review) {
        return convertReviewsToResponses(List.of(review)).get(0);
    }

    private List<PerformanceReviewResponse> convertReviewsToResponses(List<PerformanceReview> reviews) {
        if (reviews.isEmpty()) {
            return List.of();
        }
        Map<String, User> people = userRepository.byId(
                reviews.stream().map(PerformanceReview::getEmployeeId).toList());
        Map<String, ReviewCycle> cycles = reviewCycleRepository
                .findAllById(reviews.stream().map(PerformanceReview::getCycleId).filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(ReviewCycle::getId, c -> c));
        return reviews.stream().map(r -> convertReviewToResponse(r, people, cycles)).toList();
    }

    private static PerformanceReviewResponse convertReviewToResponse(PerformanceReview review,
            Map<String, User> people, Map<String, ReviewCycle> cycles) {
        PerformanceReviewResponse response = new PerformanceReviewResponse();
        response.setId(review.getId());
        response.setEmployeeId(review.getEmployeeId());
        response.setCycleId(review.getCycleId());
        response.setEmployeeRatings(review.getEmployeeRatings());
        response.setEmployeeComment(review.getEmployeeComment());
        response.setAchievements(review.getAchievements());
        response.setChallenges(review.getChallenges());
        response.setGoals(review.getGoals());
        response.setHrRatings(review.getHrRatings());
        response.setHrComment(review.getHrComment());
        response.setFinalScore(review.getFinalScore());
        response.setStatus(review.getStatus().toString());
        response.setSubmittedAt(review.getSubmittedAt());
        response.setReviewedAt(review.getReviewedAt());
        response.setCreatedAt(review.getCreatedAt());

        // Get employee name with fallback
        Optional.ofNullable(people.get(review.getEmployeeId())).ifPresentOrElse(
                user -> response.setEmployeeName(user.getName()),
                () -> response.setEmployeeName("Unknown Employee (ID: " + review.getEmployeeId() + ")"));

        // Get cycle name
        Optional.ofNullable(cycles.get(review.getCycleId())).ifPresent(cycle -> response.setCycleName(cycle.getName()));

        return response;
    }
}

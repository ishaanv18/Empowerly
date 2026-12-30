package com.empowerly.service;

import com.empowerly.model.Attendance;
import com.empowerly.model.Leave;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * What one person did on the working days of a month. Payroll and the monthly report both count with this, so they
 * always agree.
 *
 * @param missing working days that have passed with no check-in and no approved leave
 */
public record DayCount(int working, int present, int halfDays, int late, int paidLeave, int unpaidLeave, int missing,
        double hours, double overtimeHours) {

    static final DayCount NONE = new DayCount(0, 0, 0, 0, 0, 0, 0, 0, 0);

    /**
     * Gives each working day one result: on leave, present, half day or missing. Leave comes first, because approving
     * it also writes attendance rows.
     */
    static DayCount of(List<Leave> approved, List<Attendance> rows, List<LocalDate> workingDays, LocalDate today) {
        List<Attendance> records = rows.stream().filter(a -> !"LEAVE".equals(a.getStatus())).toList();
        Map<LocalDate, Attendance> byDay = records.stream()
                .collect(Collectors.toMap(Attendance::getDate, a -> a, (first, second) -> first));
        int present = 0, half = 0, late = 0, paid = 0, unpaid = 0, missing = 0;
        for (LocalDate day : workingDays) {
            Optional<Leave> leave = approved.stream()
                    .filter(l -> !day.isBefore(l.getStartDate()) && !day.isAfter(l.getEndDate())).findFirst();
            Attendance record = byDay.get(day);
            if (leave.isPresent()) {
                if (Boolean.TRUE.equals(leave.get().getIsUnpaid())) {
                    unpaid++;
                } else {
                    paid++;
                }
            } else if (record != null) {
                if ("HALF_DAY".equals(record.getAttendanceStatus())) {
                    half++;
                } else {
                    present++;
                }
                if (Boolean.TRUE.equals(record.getIsLate()) || "LATE".equals(record.getAttendanceStatus())) {
                    late++;
                }
            } else if (day.isBefore(today)) {
                missing++;
            }
        }
        // Rows the system closed are left out: the hours after work on them are not real
        List<Attendance> real = records.stream().filter(a -> !Boolean.TRUE.equals(a.getAutoClosed())).toList();
        double hours = real.stream().filter(a -> a.getTotalWorkHours() != null)
                .mapToDouble(Attendance::getTotalWorkHours).sum();
        long overtime = real.stream().filter(a -> a.getOvertimeMinutes() != null)
                .mapToLong(Attendance::getOvertimeMinutes).sum();
        return new DayCount(workingDays.size(), present, half, late, paid, unpaid, missing, tenth(hours),
                tenth(overtime / 60.0));
    }

    static DayCount sum(Collection<DayCount> all) {
        return all.stream().reduce(NONE, (a, b) -> new DayCount(a.working + b.working, a.present + b.present,
                a.halfDays + b.halfDays, a.late + b.late, a.paidLeave + b.paidLeave, a.unpaidLeave + b.unpaidLeave,
                a.missing + b.missing, tenth(a.hours + b.hours), tenth(a.overtimeHours + b.overtimeHours)));
    }

    /** Percent of the days people were due in that they came, a half day being half. Empty when nobody was due yet. */
    @JsonProperty
    public Integer attendance() {
        int due = present + halfDays + missing;
        return due == 0 ? null : (int) Math.round(100 * (present + halfDays / 2.0) / due);
    }

    private static double tenth(double n) {
        return Math.round(n * 10) / 10.0;
    }
}

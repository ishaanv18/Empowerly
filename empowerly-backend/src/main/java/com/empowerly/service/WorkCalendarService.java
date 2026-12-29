package com.empowerly.service;

import com.empowerly.model.Holiday;
import com.empowerly.model.WorkWeek;
import com.empowerly.repository.HolidayRepository;
import com.empowerly.repository.WorkWeekRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Which days the company works: every day except the weekly days off and the holidays. */
@Service
@RequiredArgsConstructor
public class WorkCalendarService {

    private final WorkWeekRepository weeks;
    private final HolidayRepository holidays;
    private final AuditLogService audit;

    public record View(Map<DayOfWeek, List<Integer>> daysOff, List<Holiday> holidays) {
    }

    public View view() {
        return new View(daysOff(), holidays.findAllByOrderByDateAsc());
    }

    public View setDaysOff(Map<DayOfWeek, List<Integer>> chosen, String userId) {
        if (chosen == null) {
            throw new IllegalArgumentException("Choose the weekly days off");
        }
        Map<DayOfWeek, List<Integer>> clean = new TreeMap<>();
        chosen.forEach((day, nth) -> {
            if (nth == null || !WorkWeek.EVERY.containsAll(nth)) {
                throw new IllegalArgumentException("Weeks of the month run from 1 to 5");
            }
            if (!nth.isEmpty()) {
                clean.put(day, nth.stream().distinct().sorted().toList());
            }
        });
        if (clean.size() == 7 && clean.values().stream().allMatch(WorkWeek.EVERY::equals)) {
            throw new IllegalArgumentException("Leave at least one working day in the week");
        }
        WorkWeek week = new WorkWeek();
        week.setDaysOff(clean);
        weeks.save(week);
        log(userId, "Weekly days off changed", Map.of("daysOff", clean.toString()));
        return view();
    }

    public View addHoliday(LocalDate date, String name, String userId) {
        String title = name == null ? "" : name.trim();
        if (title.isEmpty() || title.length() > 80) {
            throw new IllegalArgumentException("Give the holiday a name of up to 80 characters");
        }
        holidays.save(new Holiday(date.toString(), title));
        log(userId, "Holiday saved: " + title, Map.of("date", date.toString()));
        return view();
    }

    public View removeHoliday(LocalDate date, String userId) {
        holidays.deleteById(date.toString());
        log(userId, "Holiday removed", Map.of("date", date.toString()));
        return view();
    }

    public List<LocalDate> workingDays(YearMonth month) {
        return workingDays(month.atDay(1), month.atEndOfMonth());
    }

    /** Both days are included. */
    public List<LocalDate> workingDays(LocalDate first, LocalDate last) {
        Map<DayOfWeek, List<Integer>> off = daysOff();
        Set<String> closed = holidays.findAll().stream().map(Holiday::getDate).collect(Collectors.toSet());
        return first.datesUntil(last.plusDays(1))
                .filter(d -> !off.getOrDefault(d.getDayOfWeek(), List.of()).contains((d.getDayOfMonth() + 6) / 7))
                .filter(d -> !closed.contains(d.toString()))
                .toList();
    }

    private Map<DayOfWeek, List<Integer>> daysOff() {
        return weeks.findById(WorkWeek.ID).orElseGet(WorkWeek::new).getDaysOff();
    }

    private void log(String userId, String what, Map<String, Object> details) {
        audit.logAction(userId, "CALENDAR_UPDATE", "WORK_CALENDAR", WorkWeek.ID, what, details, null, null);
    }
}

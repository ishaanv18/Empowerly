package com.empowerly.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The company's weekly days off. There is only ever one. */
@Document(collection = "work_week")
@Data
public class WorkWeek {

    public static final String ID = "company";
    public static final List<Integer> EVERY = List.of(1, 2, 3, 4, 5);

    @Id
    private String id = ID;

    /** Each day off, with the weeks of the month it applies to: Saturday [2, 4] is the 2nd and 4th Saturday. */
    private Map<DayOfWeek, List<Integer>> daysOff = new TreeMap<>(
            Map.of(DayOfWeek.SATURDAY, EVERY, DayOfWeek.SUNDAY, EVERY));
}

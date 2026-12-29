package com.empowerly.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** How many days of each type everyone gets from this year on, until a later year has its own. */
@Document(collection = "leave_days")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LeaveDays {

    @Id
    private Integer year;

    private Integer casual;
    private Integer sick;
    private Integer paid;
}

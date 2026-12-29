package com.empowerly.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "holidays")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Holiday {

    /** The day itself, such as 2027-01-26. Being the id keeps it to one holiday a day. */
    @Id
    private String date;

    private String name;
}

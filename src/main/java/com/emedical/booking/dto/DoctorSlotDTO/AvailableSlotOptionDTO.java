package com.emedical.booking.dto.DoctorSlotDTO;

import java.time.LocalTime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AvailableSlotOptionDTO {

    private LocalTime startTime;
    private LocalTime endTime;
    private int availableCount;
    private String session;
}

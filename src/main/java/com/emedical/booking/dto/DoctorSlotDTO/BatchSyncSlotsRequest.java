package com.emedical.booking.dto.DoctorSlotDTO;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class BatchSyncSlotsRequest {

    private Long doctorId;
    private List<LocalDate> dates;
    private Integer durationMinutes;
    private List<TimeRangeDTO> slots;

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class TimeRangeDTO {
        private LocalTime startTime;
        private LocalTime endTime;
    }
}

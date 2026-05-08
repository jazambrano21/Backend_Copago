package com.hackathon.copayagent.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatResponse {
    private String specialty;
    private String coverage;
    private double estimatedCopay;
    private String recommendedHospital;
    private String priority;
}

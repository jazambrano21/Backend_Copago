package com.hackathon.copayagent.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IntelligentAnalysisResult {
    private String especialidad;
    private String prioridad;
    private String tipoConsulta;
    private String hospitalRecomendado;
    private String razonRecomendacion;
    private Double precioEstimado;
    private Double copagoEstimado;
    private Double coberturaAplicada;
    private String recomendacionesAdicionales;
}

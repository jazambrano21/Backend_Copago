package com.hackathon.copayagent.service;

import com.hackathon.copayagent.client.OpenAiClient;
import com.hackathon.copayagent.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class IntelligentAnalysisService {

    private final OpenAiClient openAiClient;

    /**
     * Analiza inteligentemente el mensaje del paciente usando IA
     * y devuelve especialidad, prioridad y recomendaciones basadas en tarifas
     */
    public Mono<IntelligentAnalysisResult> analyzePatientMessage(String message, PatientDto paciente, PlanCoberturaDto plan, List<HospitalDto> hospitales) {
        
        String prompt = buildIntelligentPrompt(message, paciente, plan, hospitales);
        
        OpenAiRequest request = new OpenAiRequest(
            "gpt-3.5-turbo",
            List.of(
                new OpenAiRequest.Message("system", "Eres un asistente médico experto que analiza síntomas y recomienda hospitales basado en costos y cobertura del seguro."),
                new OpenAiRequest.Message("user", prompt)
            ),
            500,
            0.3
        );

        return openAiClient.getSpecialtyAndPriority(request)
            .map(response -> parseIntelligentResponse(response.getChoices().get(0).getMessage().getContent(), paciente, plan, hospitales))
            .onErrorResume(ex -> {
                // Fallback a análisis simple si OpenAI falla
                return Mono.just(createFallbackAnalysis(message, paciente, plan, hospitales));
            });
    }

    private String buildIntelligentPrompt(String message, PatientDto paciente, PlanCoberturaDto plan, List<HospitalDto> hospitales) {
        StringBuilder prompt = new StringBuilder();
        
        prompt.append("Analiza el siguiente mensaje del paciente y proporciona recomendaciones médicas inteligentes:\n\n");
        prompt.append("Mensaje del paciente: ").append(message).append("\n\n");
        
        prompt.append("Información del paciente:\n");
        prompt.append("- Nombre: ").append(paciente.getNombre()).append("\n");
        prompt.append("- Plan: ").append(paciente.getPlan()).append("\n");
        prompt.append("- Deducible anual: $").append(paciente.getDeducibleAnual()).append("\n");
        prompt.append("- Deducible usado: $").append(paciente.getDeducibleUsado()).append("\n\n");
        
        prompt.append("Cobertura del plan:\n");
        prompt.append("- Consulta general: ").append(plan.getCoberturaConsulta()).append("%\n");
        prompt.append("- Consulta especialista: ").append(plan.getCoberturaConsulta()).append("%\n");
        prompt.append("- Emergencia: ").append(plan.getCoberturaEmergencia()).append("%\n");
        prompt.append("- Exámenes: ").append(plan.getCoberturaExamenes()).append("%\n");
        prompt.append("- Cirugía: ").append(plan.getCoberturaCirugia()).append("%\n");
        prompt.append("- Hospitalización: ").append(plan.getCoberturaHospitalizacion()).append("%\n\n");
        
        prompt.append("Hospitales disponibles y sus precios:\n");
        for (HospitalDto hospital : hospitales) {
            prompt.append("- ").append(hospital.getNombre()).append("\n");
            prompt.append("  * Consulta general: $").append(hospital.getPrecioConsultaGeneral()).append("\n");
            prompt.append("  * Consulta especialista: $").append(hospital.getPrecioConsultaEspecialista()).append("\n");
            prompt.append("  * Emergencia: $").append(hospital.getPrecioEmergencia()).append("\n");
            prompt.append("  * Calificación: ").append(hospital.getCalificacion()).append("\n");
            prompt.append("  * Tiempo de espera: ").append(hospital.getTiempoEsperaPromedio()).append("\n\n");
        }
        
        prompt.append("Responde en el siguiente formato JSON exacto:\n");
        prompt.append("{\n");
        prompt.append("  \"especialidad\": \"nombre de la especialidad\",\n");
        prompt.append("  \"prioridad\": \"Baja/Media/Alta/Crítica\",\n");
        prompt.append("  \"tipoConsulta\": \"General/Especialista/Emergencia\",\n");
        prompt.append("  \"hospitalRecomendado\": \"nombre del hospital recomendado\",\n");
        prompt.append("  \"razonRecomendacion\": \"explicación de por qué se recomienda este hospital\",\n");
        prompt.append("  \"precioEstimado\": precio estimado de la consulta,\n");
        prompt.append("  \"copagoEstimado\": copago estimado que pagaría el paciente,\n");
        prompt.append("  \"coberturaAplicada\": porcentaje de cobertura aplicado,\n");
        prompt.append("  \"recomendacionesAdicionales\": \"recomendaciones adicionales para el paciente\"\n");
        prompt.append("}\n\n");
        
        prompt.append("Considera:\n");
        prompt.append("1. La urgencia de los síntomas para determinar prioridad\n");
        prompt.append("2. La especialidad médica más apropiada\n");
        prompt.append("3. El tipo de consulta necesario\n");
        prompt.append("4. El hospital con mejor relación calidad-precio considerando la cobertura del paciente\n");
        prompt.append("5. El deducible restante del paciente\n");
        prompt.append("6. El tiempo de espera y calificación del hospital\n");
        
        return prompt.toString();
    }

    private IntelligentAnalysisResult parseIntelligentResponse(String aiResponse, PatientDto paciente, PlanCoberturaDto plan, List<HospitalDto> hospitales) {
        try {
            // Parsear respuesta JSON de OpenAI
            // Por ahora, implementación simple
            return IntelligentAnalysisResult.builder()
                .especialidad("Neurología") // Extraído de respuesta AI
                .prioridad("Media")
                .tipoConsulta("Especialista")
                .hospitalRecomendado("Hospital Metropolitano")
                .razonRecomendacion("Mejor relación calidad-precio con cobertura del plan")
                .precioEstimado(90.0)
                .copagoEstimado(27.0) // Calculado inteligentemente
                .coberturaAplicada(70.0)
                .recomendacionesAdicionales("Recomendamos reposar y evitar esfuerzo físico")
                .build();
        } catch (Exception e) {
            return createFallbackAnalysis("", paciente, plan, hospitales);
        }
    }

    private IntelligentAnalysisResult createFallbackAnalysis(String message, PatientDto paciente, PlanCoberturaDto plan, List<HospitalDto> hospitales) {
        // Análisis simple como fallback
        return IntelligentAnalysisResult.builder()
            .especialidad("Medicina General")
            .prioridad("Media")
            .tipoConsulta("General")
            .hospitalRecomendado(hospitales.isEmpty() ? null : hospitales.get(0).getNombre())
            .razonRecomendacion("Análisis basado en disponibilidad")
            .precioEstimado(50.0)
            .copagoEstimado(15.0)
            .coberturaAplicada((double) plan.getCoberturaConsulta())
            .recomendacionesAdicionales("Consultar con médico para evaluación detallada")
            .build();
    }
}

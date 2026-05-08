package com.hackathon.copayagent.client;

import com.hackathon.copayagent.dto.HospitalDto;
import com.hackathon.copayagent.dto.PatientDto;
import com.hackathon.copayagent.dto.PlanCoberturaDto;
import com.hackathon.copayagent.dto.EspecialidadSintomaDto;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import java.util.List;

@Component
@RequiredArgsConstructor
public class NotionClient {
    // WebClient configurado para consumir la API oficial de Notion
    private final WebClient notionWebClient;

    // Token de acceso a Notion (variable de entorno o application.yml)
    @Value("${notion.token:}")
    private String notionToken;

    /**
     * Método helper para parsear valores de porcentaje como "80 %" a 80
     */
    private int parsePercentage(String percentageText) {
        if (percentageText == null || percentageText.isEmpty()) {
            return 0;
        }
        // Remover espacios y símbolo de porcentaje
        String clean = percentageText.replace("%", "").replace(" ", "").trim();
        try {
            return Integer.parseInt(clean);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Método helper para parsear precios como "50,00 US$" a 50.0
     */
    private double parsePrice(String priceText) {
        if (priceText == null || priceText.isEmpty()) {
            return 0;
        }
        // Remover símbolos de moneda y espacios
        String clean = priceText.replace("US$", "").replace("$", "").replace(" ", "").replace(",", ".").trim();
        try {
            return Double.parseDouble(clean);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Método helper para parsear calificaciones como "4,9" a 4.9
     */
    private double parseRating(String ratingText) {
        if (ratingText == null || ratingText.isEmpty()) {
            return 0;
        }
        // Reemplazar coma por punto decimal
        String clean = ratingText.replace(",", ".").trim();
        try {
            return Double.parseDouble(clean);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Método helper para extraer cobertura de diferentes tipos de campos
     */
    private int extractCoverage(com.fasterxml.jackson.databind.JsonNode props, String fieldName) {
        com.fasterxml.jackson.databind.JsonNode fieldNode = props.get(fieldName);
        if (fieldNode == null) {
            System.out.println("DEBUG - Campo " + fieldName + " no encontrado");
            return 0;
        }
        
        System.out.println("DEBUG - Campo " + fieldName + " encontrado: " + fieldNode);
        
        // Intentar rich_text primero
        if (fieldNode.has("rich_text") && fieldNode.get("rich_text").size() > 0) {
            String value = fieldNode.get("rich_text").get(0).get("plain_text").asText("");
            System.out.println("DEBUG - Valor rich_text de " + fieldName + ": " + value);
            return parsePercentage(value);
        }
        
        // Intentar select
        if (fieldNode.has("select") && fieldNode.get("select").has("name")) {
            String value = fieldNode.get("select").get("name").asText("");
            System.out.println("DEBUG - Valor select de " + fieldName + ": " + value);
            return parsePercentage(value);
        }
        
        // Intentar number
        if (fieldNode.has("number")) {
            double value = fieldNode.get("number").asDouble(0);
            System.out.println("DEBUG - Valor number de " + fieldName + ": " + value);
            return (int) value;
        }
        
        System.out.println("DEBUG - No se pudo extraer valor de " + fieldName);
        return 0;
    }

    // ID de la base de datos de pacientes en Notion
    @Value("${notion.database.pacientes:}")
    private String pacientesDbId;
    // ID de la base de datos de planes en Notion
    @Value("${notion.database.planes:}")
    private String planesDbId;
    // ID de la base de datos de hospitales en Notion
    @Value("${notion.database.hospitales:}")
    private String hospitalesDbId;
    // ID de la base de datos de especialidades en Notion
    @Value("${notion.database.especialidades:}")
    private String especialidadesDbId;

    /**
     * Obtiene los datos del paciente por clientId.
     * @param clientId ID del paciente
     * @return Mono<PatientDto> con los datos del paciente
     */
    public Mono<PatientDto> getPacienteByClientId(String clientId) {
        if (notionToken == null || notionToken.isEmpty() || pacientesDbId == null || pacientesDbId.isEmpty()) {
            return Mono.error(new RuntimeException("Variables de entorno de Notion no configuradas: NOTION_TOKEN o NOTION_DB_PACIENTES"));
        }
        return notionWebClient.post()
                .uri(uriBuilder -> uriBuilder.path("/databases/{databaseId}/query").build(pacientesDbId))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + notionToken)
                .header("Notion-Version", "2022-06-28")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{" +
                        "\"filter\": {\"property\": \"ClientId\", \"rich_text\": {\"equals\": \"" + clientId + "\"}}" +
                        "}")
                .retrieve()
                .bodyToMono(String.class)
                .map(json -> {
                    try {
                        com.fasterxml.jackson.databind.JsonNode root = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
                        com.fasterxml.jackson.databind.JsonNode results = root.get("results");
                        if (results != null && results.isArray() && results.size() > 0) {
                            com.fasterxml.jackson.databind.JsonNode props = results.get(0).get("properties");
                            // Extraer campos con manejo flexible
                            String nombre = "";
                            String clientIdValue = "";
                            String plan = "";
                            double deducibleAnual = 0;
                            double deducibleUsado = 0;
                            
                            java.util.Iterator<java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode>> fields = props.fields();
                            while (fields.hasNext()) {
                                java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode> field = fields.next();
                                String fieldName = field.getKey();
                                com.fasterxml.jackson.databind.JsonNode fieldValue = field.getValue();
                                
                                // Nombre - campo title
                                if (fieldName.contains("Nombre") && fieldValue.has("title") && fieldValue.get("title").size() > 0) {
                                    nombre = fieldValue.get("title").get(0).get("plain_text").asText("");
                                }
                                // ClientId - campo rich_text
                                if (fieldName.contains("ClientId") && fieldValue.has("rich_text") && fieldValue.get("rich_text").size() > 0) {
                                    clientIdValue = fieldValue.get("rich_text").get(0).get("plain_text").asText("");
                                }
                                // Plan - campo select
                                if (fieldName.contains("Plan") && fieldValue.has("select") && fieldValue.get("select").has("name")) {
                                    plan = fieldValue.get("select").get("name").asText("");
                                }
                                // Deducible anual - campo number
                                if (fieldName.contains("Deducible") && fieldName.contains("anual") && fieldValue.has("number")) {
                                    deducibleAnual = fieldValue.get("number").asDouble(0);
                                }
                                // Deducible usado - campo number
                                if (fieldName.contains("Deducible") && fieldName.contains("usado") && fieldValue.has("number")) {
                                    deducibleUsado = fieldValue.get("number").asDouble(0);
                                }
                            }
                            return PatientDto.builder()
                                    .nombre(nombre)
                                    .clientId(clientIdValue)
                                    .plan(plan)
                                    .deducibleAnual(deducibleAnual)
                                    .deducibleUsado(deducibleUsado)
                                    .build();
                        }
                        return null;
                    } catch (Exception e) {
                        throw new RuntimeException("Error parseando paciente de Notion: " + e.getMessage());
                    }
                })
                .onErrorResume(WebClientResponseException.class, ex -> Mono.error(new RuntimeException("Error consultando paciente en Notion: " + ex.getMessage())));
    }

    /**
     * Obtiene el plan de cobertura por nombre de plan.
     * @param plan Nombre del plan (ej: "Básico", "Plus", "Premium")
     * @return Mono<PlanCoberturaDto> con los datos del plan
     */
    public Mono<PlanCoberturaDto> getPlanCoberturaByNombre(String plan) {
        if (notionToken == null || notionToken.isEmpty() || planesDbId == null || planesDbId.isEmpty()) {
            return Mono.error(new RuntimeException("Variables de entorno de Notion no configuradas: NOTION_TOKEN o NOTION_DB_PLANES"));
        }
        return notionWebClient.post()
                .uri(uriBuilder -> uriBuilder.path("/databases/{databaseId}/query").build(planesDbId))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + notionToken)
                .header("Notion-Version", "2022-06-28")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{" +
                        "\"filter\": {\"property\": \"Plan\", \"rich_text\": {\"equals\": \"" + plan + "\"}}" +
                        "}")
                .retrieve()
                .bodyToMono(String.class)
                .map(json -> {
                    try {
                        System.out.println("DEBUG - JSON de Planes: " + json);
                        com.fasterxml.jackson.databind.JsonNode root = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
                        com.fasterxml.jackson.databind.JsonNode results = root.get("results");
                        if (results != null && results.isArray() && results.size() > 0) {
                            com.fasterxml.jackson.databind.JsonNode props = results.get(0).get("properties");
                            System.out.println("DEBUG - Properties de Planes: " + props);
                            
                            // Extraer nombre del plan - puede ser rich_text o title
                            String nombre = "";
                            com.fasterxml.jackson.databind.JsonNode planNode = props.get("Plan");
                            if (planNode != null) {
                                if (planNode.has("rich_text") && planNode.get("rich_text").size() > 0) {
                                    nombre = planNode.get("rich_text").get(0).get("plain_text").asText("");
                                } else if (planNode.has("title") && planNode.get("title").size() > 0) {
                                    nombre = planNode.get("title").get(0).get("plain_text").asText("");
                                }
                            }
                            
                            // Extraer coberturas con manejo seguro
                            int coberturaConsulta = extractCoverage(props, "Cobertura consulta (%)");
                            int coberturaEmergencia = extractCoverage(props, "Cobertura emergencia (%)");
                            int coberturaExamenes = extractCoverage(props, "Cobertura exámenes (%)");
                            int coberturaCirugia = extractCoverage(props, "Cobertura cirugía (%)");
                            int coberturaHospitalizacion = extractCoverage(props, "Cobertura hospitalización (%)");
                            
                            System.out.println("DEBUG - Plan extraído: " + nombre + " - " + coberturaConsulta + "%, " + coberturaEmergencia + "%, " + coberturaExamenes + "%, " + coberturaCirugia + "%, " + coberturaHospitalizacion + "%");
                            
                            return PlanCoberturaDto.builder()
                                    .plan(nombre)
                                    .coberturaConsulta(coberturaConsulta)
                                    .coberturaEmergencia(coberturaEmergencia)
                                    .coberturaExamenes(coberturaExamenes)
                                    .coberturaCirugia(coberturaCirugia)
                                    .coberturaHospitalizacion(coberturaHospitalizacion)
                                    .build();
                        }
                        return null;
                    } catch (Exception e) {
                        throw new RuntimeException("Error parseando plan de Notion: " + e.getMessage());
                    }
                })
                .onErrorResume(WebClientResponseException.class, ex -> Mono.error(new RuntimeException("Error consultando plan en Notion: " + ex.getMessage())));
    }

    /**
     * Obtiene la lista de hospitales que aceptan el plan y tienen la especialidad.
     * @param plan Nombre del plan del paciente
     * @param especialidad Especialidad médica detectada
     * @return Mono<List<HospitalDto>> con hospitales compatibles
     */
    public Mono<List<HospitalDto>> getHospitalesByPlanYEspecialidad(String plan, String especialidad) {
        if (notionToken == null || notionToken.isEmpty() || hospitalesDbId == null || hospitalesDbId.isEmpty()) {
            return Mono.error(new RuntimeException("Variables de entorno de Notion no configuradas: NOTION_TOKEN o NOTION_DB_HOSPITALES"));
        }
        // Aquí deberías hacer un filtro compuesto en Notion, pero si no es posible, filtra en Java tras obtener todos los hospitales
                return notionWebClient.post()
                                .uri(uriBuilder -> uriBuilder.path("/databases/{databaseId}/query").build(hospitalesDbId))
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + notionToken)
                                .header("Notion-Version", "2022-06-28")
                                .contentType(MediaType.APPLICATION_JSON)
                                .bodyValue("{}")
                                .retrieve()
                                .bodyToMono(String.class)
                                .map(json -> {
                                        java.util.List<HospitalDto> hospitales = new java.util.ArrayList<>();
                                        try {
                                                com.fasterxml.jackson.databind.JsonNode root = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
                                                com.fasterxml.jackson.databind.JsonNode results = root.get("results");
                                                if (results != null && results.isArray()) {
                                                        for (com.fasterxml.jackson.databind.JsonNode page : results) {
                                                                com.fasterxml.jackson.databind.JsonNode props = page.get("properties");
                                                                
                                                                // Extraer campos con manejo flexible
                                                                String nombre = "";
                                                                java.util.List<String> planesAceptados = new java.util.ArrayList<>();
                                                                java.util.List<String> especialidades = new java.util.ArrayList<>();
                                                                double precioConsultaGeneral = 0;
                                                                double precioConsultaEspecialista = 0;
                                                                double precioEmergencia = 0;
                                                                double calificacion = 0;
                                                                String tiempoEsperaPromedio = "";
                                                                
                                                                java.util.Iterator<java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode>> fields = props.fields();
                                                                while (fields.hasNext()) {
                                                                        java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode> field = fields.next();
                                                                        String fieldName = field.getKey();
                                                                        com.fasterxml.jackson.databind.JsonNode fieldValue = field.getValue();
                                                                        
                                                                        // Nombre - campo title
                                                                        if (fieldName.contains("Nombre") && fieldValue.has("title") && fieldValue.get("title").size() > 0) {
                                                                                nombre = fieldValue.get("title").get(0).get("plain_text").asText("");
                                                                        }
                                                                        
                                                                        // Planes aceptados - campo multi_select
                                                                        if (fieldName.contains("Planes") && fieldName.contains("aceptados") && fieldValue.has("multi_select")) {
                                                                                for (com.fasterxml.jackson.databind.JsonNode p : fieldValue.get("multi_select")) {
                                                                                        planesAceptados.add(p.get("name").asText("").toLowerCase());
                                                                                }
                                                                        }
                                                                        
                                                                        // Especialidades - campo multi_select
                                                                        if (fieldName.contains("Especialidades") && fieldValue.has("multi_select")) {
                                                                                for (com.fasterxml.jackson.databind.JsonNode e : fieldValue.get("multi_select")) {
                                                                                        especialidades.add(e.get("name").asText("").toLowerCase());
                                                                                }
                                                                        }
                                                                        
                                                                        // Precios - campos rich_text
                                                                        if (fieldName.contains("consulta") && fieldName.contains("general") && fieldValue.has("rich_text") && fieldValue.get("rich_text").size() > 0) {
                                                                                precioConsultaGeneral = parsePrice(fieldValue.get("rich_text").get(0).get("plain_text").asText(""));
                                                                        }
                                                                        if (fieldName.contains("consulta") && fieldName.contains("especialista") && fieldValue.has("rich_text") && fieldValue.get("rich_text").size() > 0) {
                                                                                precioConsultaEspecialista = parsePrice(fieldValue.get("rich_text").get(0).get("plain_text").asText(""));
                                                                        }
                                                                        if (fieldName.contains("emergencia") && fieldValue.has("rich_text") && fieldValue.get("rich_text").size() > 0) {
                                                                                precioEmergencia = parsePrice(fieldValue.get("rich_text").get(0).get("plain_text").asText(""));
                                                                        }
                                                                        
                                                                        // Calificación - campo rich_text
                                                                        if (fieldName.contains("Calific") && fieldValue.has("rich_text") && fieldValue.get("rich_text").size() > 0) {
                                                                                calificacion = parseRating(fieldValue.get("rich_text").get(0).get("plain_text").asText(""));
                                                                        }
                                                                        
                                                                        // Tiempo espera - campo rich_text
                                                                        if (fieldName.contains("Tiempo") && fieldName.contains("espera") && fieldValue.has("rich_text") && fieldValue.get("rich_text").size() > 0) {
                                                                                tiempoEsperaPromedio = fieldValue.get("rich_text").get(0).get("plain_text").asText("");
                                                                        }
                                                                }
                                                                
                                                                HospitalDto dto = HospitalDto.builder()
                                                                        .nombre(nombre)
                                                                        .planesAceptados(planesAceptados)
                                                                        .especialidades(especialidades)
                                                                        .precioConsultaGeneral(precioConsultaGeneral)
                                                                        .precioConsultaEspecialista(precioConsultaEspecialista)
                                                                        .precioEmergencia(precioEmergencia)
                                                                        .calificacion(calificacion)
                                                                        .tiempoEsperaPromedio(tiempoEsperaPromedio)
                                                                        .build();
                                                                hospitales.add(dto);
                                                        }
                                                }
                                        } catch (Exception e) {
                                                throw new RuntimeException("Error parseando hospitales de Notion: " + e.getMessage());
                                        }
                                        // Filtrar por plan y especialidad
                                        String planLower = plan.toLowerCase();
                                        String especialidadLower = especialidad.toLowerCase();
                                        return hospitales.stream()
                                                        .filter(h -> h.getPlanesAceptados().contains(planLower) && h.getEspecialidades().contains(especialidadLower))
                                                        .toList();
                                })
                                .onErrorResume(WebClientResponseException.class, ex -> Mono.error(new RuntimeException("Error consultando hospitales en Notion: " + ex.getMessage())));
    }

    /**
     * Obtiene la especialidad y prioridad a partir de un síntoma usando la tabla de especialidades_sintomas.
     * @param sintoma Texto del síntoma
     * @return Mono<EspecialidadSintomaDto> con especialidad, prioridad y precio referencial
     */
    public Mono<EspecialidadSintomaDto> getEspecialidadPorSintoma(String sintoma) {
        if (notionToken == null || notionToken.isEmpty() || especialidadesDbId == null || especialidadesDbId.isEmpty()) {
            return Mono.error(new RuntimeException("Variables de entorno de Notion no configuradas: NOTION_TOKEN o NOTION_DB_ESPECIALIDADES"));
        }
                // Traer todas las filas de la tabla de especialidades-síntomas y mapear manualmente
                return notionWebClient.post()
                                .uri(uriBuilder -> uriBuilder.path("/databases/{databaseId}/query").build(especialidadesDbId))
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + notionToken)
                                .header("Notion-Version", "2022-06-28")
                                .contentType(MediaType.APPLICATION_JSON)
                                .bodyValue("{}")
                                .retrieve()
                                .bodyToMono(String.class)
                                .flatMapMany(json -> {
                                        // Log para debugging
                                        System.out.println("DEBUG - JSON de Notion: " + json);
                                        // Parsear el JSON manualmente para extraer la lista de EspecialidadSintomaDto
                                        // Espera un objeto con propiedad 'results' que es un array de páginas
                                        try {
                                                com.fasterxml.jackson.databind.JsonNode root = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
                                                System.out.println("DEBUG - Root: " + root);
                                                com.fasterxml.jackson.databind.JsonNode results = root.get("results");
                                                System.out.println("DEBUG - Results: " + results);
                                                java.util.List<EspecialidadSintomaDto> lista = new java.util.ArrayList<>();
                                                if (results != null && results.isArray()) {
                                                        for (com.fasterxml.jackson.databind.JsonNode page : results) {
                                                                System.out.println("DEBUG - Page: " + page);
                                                                // Extraer campos según la estructura de Notion
                                                                com.fasterxml.jackson.databind.JsonNode props = page.get("properties");
                                                                System.out.println("DEBUG - Properties: " + props);
                                                                if (props == null) {
                                                                        System.out.println("DEBUG - Properties es null");
                                                                        continue;
                                                                }
                                                                
                                                                // Intentar obtener las propiedades con nombres comunes
                                                                String especialidad = "";
                                                                String prioridad = "";
                                                                String tipoConsulta = "";
                                                                double precioReferencial = 0;
                                                                java.util.List<String> keywords = new java.util.ArrayList<>();
                                                                
                                                                // Buscar propiedades por nombres exactos según la estructura real
                                                                java.util.Iterator<java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode>> fields = props.fields();
                                                                while (fields.hasNext()) {
                                                                        java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode> field = fields.next();
                                                                        String fieldName = field.getKey();
                                                                        com.fasterxml.jackson.databind.JsonNode fieldValue = field.getValue();
                                                                        
                                                                        System.out.println("DEBUG - Campo: " + fieldName + " = " + fieldValue);
                                                                        
                                                                        // Especialidad - campo title
                                                                        if (fieldName.toLowerCase().contains("especialidad") && fieldValue.has("title") && fieldValue.get("title").size() > 0) {
                                                                                especialidad = fieldValue.get("title").get(0).get("plain_text").asText("");
                                                                                System.out.println("DEBUG - Especialidad extraída: " + especialidad);
                                                                        }
                                                                        // Prioridad - campo select
                                                                        if (fieldName.toLowerCase().contains("prioridad") && fieldValue.has("select") && fieldValue.get("select").has("name")) {
                                                                                prioridad = fieldValue.get("select").get("name").asText("");
                                                                                System.out.println("DEBUG - Prioridad extraída: " + prioridad);
                                                                        }
                                                                        // Tipo de consulta - campo select
                                                                        if (fieldName.toLowerCase().contains("tipo") && fieldName.toLowerCase().contains("consulta") && fieldValue.has("select") && fieldValue.get("select").has("name")) {
                                                                                tipoConsulta = fieldValue.get("select").get("name").asText("");
                                                                                System.out.println("DEBUG - Tipo consulta extraído: " + tipoConsulta);
                                                                        }
                                                                        // Precio referencial (USD) - campo number
                                                                        if ((fieldName.toLowerCase().contains("precio") && fieldName.toLowerCase().contains("referencial")) && fieldValue.has("number")) {
                                                                                precioReferencial = fieldValue.get("number").asDouble(0);
                                                                                System.out.println("DEBUG - Precio extraído: " + precioReferencial);
                                                                        }
                                                                        // Keywords (coma-separadas) - campo rich_text
                                                                        if ((fieldName.toLowerCase().contains("keywords") || fieldName.toLowerCase().contains("coma")) && fieldValue.has("rich_text")) {
                                                                                String keywordsText = "";
                                                                                for (com.fasterxml.jackson.databind.JsonNode textNode : fieldValue.get("rich_text")) {
                                                                                        if (textNode.has("plain_text")) {
                                                                                                keywordsText += textNode.get("plain_text").asText();
                                                                                        }
                                                                                }
                                                                                System.out.println("DEBUG - Keywords text: " + keywordsText);
                                                                                // Procesar keywords separadas por coma
                                                                                String[] keywordArray = keywordsText.split(",");
                                                                                for (String kw : keywordArray) {
                                                                                        String cleanKeyword = kw.trim().toLowerCase();
                                                                                        if (!cleanKeyword.isEmpty()) {
                                                                                                keywords.add(cleanKeyword);
                                                                                        }
                                                                                }
                                                                                System.out.println("DEBUG - Keywords procesadas: " + keywords);
                                                                        }
                                                                }
                                                                
                                                                System.out.println("DEBUG - Extraído: especialidad=" + especialidad + ", prioridad=" + prioridad + ", tipoConsulta=" + tipoConsulta + ", keywords=" + keywords);
                                                                
                                                                EspecialidadSintomaDto dto = EspecialidadSintomaDto.builder()
                                                                                .especialidad(especialidad)
                                                                                .prioridad(prioridad)
                                                                                .tipoConsulta(tipoConsulta)
                                                                                .precioReferencialUSD(precioReferencial)
                                                                                .keywords(keywords)
                                                                                .build();
                                                                lista.add(dto);
                                                        }
                                                }
                                                return reactor.core.publisher.Flux.fromIterable(lista);
                                        } catch (Exception e) {
                                                System.out.println("DEBUG - Error parseando: " + e.getMessage());
                                                e.printStackTrace();
                                                return reactor.core.publisher.Flux.error(new RuntimeException("Error parseando especialidades de Notion: " + e.getMessage()));
                                        }
                                })
                                .collectList()
                                .map(lista -> {
                                    System.out.println("DEBUG - Lista de especialidades obtenida: " + lista.size() + " elementos");
                                    for (EspecialidadSintomaDto dto : lista) {
                                        System.out.println("DEBUG - Especialidad: " + dto.getEspecialidad() + ", Keywords: " + dto.getKeywords());
                                    }
                                    
                                    EspecialidadSintomaDto resultado = lista.stream()
                                                .filter(e -> {
                                                    boolean match = e.getKeywords().stream().anyMatch(k -> sintoma.toLowerCase().contains(k));
                                                    System.out.println("DEBUG - Comparando '" + sintoma.toLowerCase() + "' con keywords de " + e.getEspecialidad() + ": " + match);
                                                    return match;
                                                })
                                                .findFirst().orElse(null);
                                    
                                    System.out.println("DEBUG - Resultado final: " + (resultado != null ? resultado.getEspecialidad() : "NULL"));
                                    return resultado;
                                })
                                .onErrorResume(WebClientResponseException.class, ex -> Mono.error(new RuntimeException("Error consultando especialidad en Notion: " + ex.getMessage())));
    }

    /**
     * Consulta hospitales afiliados por especialidad en Notion.
     * Debes mapear la respuesta JSON de Notion a una lista de HospitalDto.
     *
     * @param specialty Especialidad médica
     * @return Mono<List<HospitalDto>> con hospitales compatibles
     */
    public Mono<List<HospitalDto>> getHospitalsBySpecialty(String specialty) {
        // Ejemplo de consulta a la base de datos de hospitales usando filtro por especialidad
        return notionWebClient.post()
                .uri(uriBuilder -> uriBuilder.path("/databases/{databaseId}/query").build(hospitalesDbId))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + notionToken)
                .header("Notion-Version", "2022-06-28")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{" +
                        "\"filter\": {\"property\": \"specialty\", \"rich_text\": {\"equals\": \"" + specialty + "\"}}" +
                        "}")
                .retrieve()
                // TODO: Mapear la respuesta JSON de Notion a una lista de HospitalDto según tu estructura
                .bodyToFlux(HospitalDto.class)
                .collectList()
                .onErrorResume(WebClientResponseException.class, ex -> Mono.error(new RuntimeException("Error consultando hospitales en Notion: " + ex.getMessage())));
    }
}

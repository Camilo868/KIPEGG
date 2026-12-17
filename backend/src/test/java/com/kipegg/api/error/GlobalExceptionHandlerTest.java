package com.kipegg.api.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kipegg.api.web.TraceContext;
import com.kipegg.api.web.TraceIdFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Unit tests for {@link TraceIdFilter} and {@link GlobalExceptionHandler}. */
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
    validator.afterPropertiesSet();

    mockMvc = MockMvcBuilders.standaloneSetup(new DummyController())
        .setControllerAdvice(new GlobalExceptionHandler())
        .setValidator(validator)
        .addFilters(new TraceIdFilter())
        .build();
  }

  @Test
  void propagatesSafeTraceIdAndGeneratesOneWhenInvalidOrMissing() throws Exception {
    mockMvc.perform(get("/api/v1/test/ok").header(TraceContext.HEADER_NAME, "client-trace-123"))
        .andExpect(status().isOk())
        .andExpect(header().string(TraceContext.HEADER_NAME, "client-trace-123"));

    mockMvc.perform(get("/api/v1/test/ok").header(TraceContext.HEADER_NAME, "bad trace\nvalue"))
        .andExpect(status().isOk())
        .andExpect(header().string(TraceContext.HEADER_NAME, matchesPattern("^[a-f0-9]{32}$")));
  }

  @Test
  void returns422ValidationErrorWithFieldsWhenBodyFailsBeanValidation() throws Exception {
    mockMvc.perform(post("/api/v1/test/validate")
            .header(TraceContext.HEADER_NAME, "trace-val-1")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"\",\"quantity\":-1}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(header().string(TraceContext.HEADER_NAME, "trace-val-1"))
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.traceId").value("trace-val-1"))
        .andExpect(jsonPath("$.fields", hasSize(2)))
        .andExpect(jsonPath("$.fields[0].field").value("name"))
        .andExpect(jsonPath("$.fields[1].field").value("quantity"));
  }

  @Test
  void returns400BadRequestForMalformedJsonInvalidUuidAndMissingHeader() throws Exception {
    mockMvc.perform(post("/api/v1/test/validate")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{invalid-json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.traceId").isNotEmpty())
        .andExpect(jsonPath("$.fields").doesNotExist());

    mockMvc.perform(get("/api/v1/test/items/not-a-uuid"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.traceId").isNotEmpty());

    mockMvc.perform(post("/api/v1/test/idempotent"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.traceId").isNotEmpty());
  }

  @Test
  void mapsDomainApiExceptionsAndMasksUnexpectedInternalErrors() throws Exception {
    mockMvc.perform(get("/api/v1/test/conflict"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("LOT_CLOSED"))
        .andExpect(jsonPath("$.message").value("El lote está cerrado."))
        .andExpect(jsonPath("$.traceId").isNotEmpty());

    mockMvc.perform(get("/api/v1/test/boom"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(jsonPath("$.message").value("Ocurrió un error interno al procesar la solicitud."))
        .andExpect(jsonPath("$.traceId").isNotEmpty());
  }

  @Test
  void logsFailuresWithTraceIdWithoutExposingCredentialsOrRequestBody(CapturedOutput output)
      throws Exception {
    mockMvc.perform(post("/api/v1/test/validate")
            .header(TraceContext.HEADER_NAME, "trace-reject-422")
            .header(HttpHeaders.AUTHORIZATION, "Bearer eyJhbGciOiJIUzI1NiJ9.secret.payload")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"SuperSecretPassword123!\",\"quantity\":-1}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.traceId").value("trace-reject-422"));

    mockMvc.perform(get("/api/v1/test/conflict")
            .header(TraceContext.HEADER_NAME, "trace-reject-409"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.traceId").value("trace-reject-409"));

    String logs = output.getOut();
    assertThat(logs)
        .contains("traceId=trace-reject-422", "status=422", "code=VALIDATION_ERROR")
        .contains("traceId=trace-reject-409", "status=409", "code=LOT_CLOSED")
        .doesNotContain("SuperSecretPassword123!")
        .doesNotContain("eyJhbGciOiJIUzI1NiJ9.secret.payload");
  }

  private record SampleRequest(
      @NotBlank(message = "El nombre es obligatorio") String name,
      @Min(value = 0, message = "Debe ser mayor o igual que 0") int quantity) {}

  @RestController
  @RequestMapping("/api/v1/test")
  private static class DummyController {

    @GetMapping("/ok")
    String ok() {
      return "ok";
    }

    @PostMapping("/validate")
    String validate(@Valid @RequestBody SampleRequest request) {
      return request.name();
    }

    @GetMapping("/items/{id}")
    String item(@PathVariable UUID id) {
      return id.toString();
    }

    @PostMapping("/idempotent")
    String idempotent(@RequestHeader("Idempotency-Key") UUID key) {
      return key.toString();
    }

    @GetMapping("/conflict")
    String conflict() {
      throw ApiException.conflict("LOT_CLOSED", "El lote está cerrado.");
    }

    @GetMapping("/boom")
    String boom() {
      throw new IllegalStateException("Sensitive SQL password leaked");
    }
  }
}

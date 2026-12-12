package com.mercury.endpoint.controller;

import com.mercury.endpoint.database.model.EndpointEntity;
import com.mercury.endpoint.exception.ConflictException;
import com.mercury.endpoint.exception.GlobalExceptionHandler;
import com.mercury.endpoint.exception.ResourceNotFoundException;
import com.mercury.endpoint.service.EndpointService;
import com.mercury.endpoint.utils.EndpointDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("EndpointController - Unit Tests")
class EndpointControllerTest {

    private MockMvc mockMvc;

    @Mock
    private EndpointService endpointService;

    @InjectMocks
    private EndpointController endpointController;

    private EndpointEntity sampleEntity;

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mockMvc = MockMvcBuilders
                .standaloneSetup(endpointController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setValidator(validator)
                .build();

        sampleEntity = new EndpointEntity("https://api.example.com/webhook", "Webhook 1", List.of("ORDER_CREATED"));
        sampleEntity.setId(1L);
        sampleEntity.setActive(true);
    }

    @Test
    @DisplayName("POST /endpoints - Should create endpoint successfully (HTTP 201)")
    void testCreateSuccess() throws Exception {
        when(endpointService.create(any(EndpointDto.class))).thenReturn(sampleEntity);

        String json = """
                {
                    "url": "https://api.example.com/webhook",
                    "name": "Webhook 1",
                    "subscribedEvents": ["ORDER_CREATED"]
                }
                """;

        mockMvc.perform(post("/endpoints")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/endpoints/1")))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.url").value("https://api.example.com/webhook"))
                .andExpect(jsonPath("$.name").value("Webhook 1"));
    }

    @Test
    @DisplayName("POST /endpoints - Should return HTTP 400 with validation error when URL is blank")
    void testCreateValidationBlankUrl() throws Exception {
        String invalidJson = """
                {
                    "url": "",
                    "name": "Webhook Without URL"
                }
                """;

        mockMvc.perform(post("/endpoints")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Erro de Validação"))
                .andExpect(jsonPath("$.errors", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$.errors[0].field").value("url"))
                .andExpect(jsonPath("$.errors[0].message").value("A URL não pode estar em branco"));
    }

    @Test
    @DisplayName("POST /endpoints - Should return HTTP 409 Conflict when attempting to register duplicate URL")
    void testCreateConflictDuplicateUrl() throws Exception {
        when(endpointService.create(any(EndpointDto.class)))
                .thenThrow(new ConflictException("An endpoint with this URL already exists: https://api.example.com/webhook"));

        String json = """
                {
                    "url": "https://api.example.com/webhook",
                    "name": "Duplicate Webhook"
                }
                """;

        mockMvc.perform(post("/endpoints")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("An endpoint with this URL already exists: https://api.example.com/webhook"));
    }

    @Test
    @DisplayName("GET /endpoints/{id} - Should return HTTP 200 when searching by existing ID")
    void testFindByIdSuccess() throws Exception {
        when(endpointService.findById(1L)).thenReturn(sampleEntity);

        mockMvc.perform(get("/endpoints/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.url").value("https://api.example.com/webhook"))
                .andExpect(jsonPath("$.name").value("Webhook 1"));
    }

    @Test
    @DisplayName("GET /endpoints/{id} - Should return HTTP 404 when endpoint does not exist")
    void testFindByIdNotFound() throws Exception {
        when(endpointService.findById(99L))
                .thenThrow(new ResourceNotFoundException("Endpoint not found with ID: 99"));

        mockMvc.perform(get("/endpoints/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Endpoint not found with ID: 99"));
    }

    @Test
    @DisplayName("GET /endpoints - Should return paginated list (HTTP 200)")
    void testFindAll() throws Exception {
        PageImpl<EndpointEntity> page = new PageImpl<>(List.of(sampleEntity), PageRequest.of(0, 10), 1);
        when(endpointService.findAll(any())).thenReturn(page);

        mockMvc.perform(get("/endpoints"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(1));
    }

    @Test
    @DisplayName("GET /endpoints/trash - Should return paginated trash (HTTP 200)")
    void testFindTrash() throws Exception {
        EndpointEntity trashEntity = new EndpointEntity("https://api.example.com/old", "Old Webhook", List.of());
        trashEntity.setId(2L);
        trashEntity.setActive(false);

        PageImpl<EndpointEntity> page = new PageImpl<>(List.of(trashEntity), PageRequest.of(0, 10), 1);
        when(endpointService.findTrash(any())).thenReturn(page);

        mockMvc.perform(get("/endpoints/trash"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].active").value(false));
    }

    @Test
    @DisplayName("PUT /endpoints/{id} - Should update endpoint successfully (HTTP 200)")
    void testUpdateSuccess() throws Exception {
        EndpointEntity updatedEntity = new EndpointEntity("https://api.example.com/updated", "Updated Name", List.of());
        updatedEntity.setId(1L);

        when(endpointService.update(eq(1L), any(EndpointDto.class))).thenReturn(updatedEntity);

        String updateJson = """
                {
                    "url": "https://api.example.com/updated",
                    "name": "Updated Name"
                }
                """;

        mockMvc.perform(put("/endpoints/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://api.example.com/updated"))
                .andExpect(jsonPath("$.name").value("Updated Name"));
    }

    @Test
    @DisplayName("PUT /endpoints/{id} - Should return HTTP 409 if URL conflicts with another endpoint")
    void testUpdateConflict() throws Exception {
        when(endpointService.update(eq(1L), any(EndpointDto.class)))
                .thenThrow(new ConflictException("Another endpoint with this URL already exists: https://api.example.com/existing"));

        String updateJson = """
                {
                    "url": "https://api.example.com/existing",
                    "name": "Conflicting Name"
                }
                """;

        mockMvc.perform(put("/endpoints/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Another endpoint with this URL already exists: https://api.example.com/existing"));
    }

    @Test
    @DisplayName("DELETE /endpoints/{id} - Should execute safe delete (HTTP 200)")
    void testDeleteSafe() throws Exception {
        when(endpointService.delete(1L)).thenReturn(true);

        mockMvc.perform(delete("/endpoints/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Endpoint moved to trash successfully."))
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("PATCH /endpoints/{id}/restore - Should restore endpoint (HTTP 200)")
    void testRestoreFromTrash() throws Exception {
        when(endpointService.restoreFromTrash(1L)).thenReturn(sampleEntity);

        mockMvc.perform(patch("/endpoints/1/restore"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("DELETE /endpoints/{id}/hard - Should execute hard delete (HTTP 204)")
    void testHardDelete() throws Exception {
        mockMvc.perform(delete("/endpoints/1/hard"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("GET /endpoints/by-event?event=USER_CREATED - Should return list of URLs via query param")
    void testFindUrlsByEvent_QueryParam_Success() throws Exception {
        List<String> urls = List.of("https://api.example.com/webhook1", "https://api.example.com/webhook2");
        when(endpointService.findUrlsBySubscribedEvent("USER_CREATED")).thenReturn(urls);

        mockMvc.perform(get("/endpoints/by-event")
                        .param("event", "USER_CREATED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0]").value("https://api.example.com/webhook1"))
                .andExpect(jsonPath("$[1]").value("https://api.example.com/webhook2"));
    }

    @Test
    @DisplayName("GET /endpoints/urls?event=USER_CREATED - Should return list of URLs via alias /urls")
    void testFindUrlsByEvent_AliasUrls_Success() throws Exception {
        List<String> urls = List.of("https://api.example.com/webhook1");
        when(endpointService.findUrlsBySubscribedEvent("USER_CREATED")).thenReturn(urls);

        mockMvc.perform(get("/endpoints/urls")
                        .param("event", "USER_CREATED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0]").value("https://api.example.com/webhook1"));
    }

    @Test
    @DisplayName("GET /endpoints/by-event/{event} - Should return list of URLs via path variable")
    void testFindUrlsByEvent_PathVariable_Success() throws Exception {
        List<String> urls = List.of("https://api.example.com/order-hook");
        when(endpointService.findUrlsBySubscribedEvent("ORDER_PLACED")).thenReturn(urls);

        mockMvc.perform(get("/endpoints/by-event/ORDER_PLACED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0]").value("https://api.example.com/order-hook"));
    }

    @Test
    @DisplayName("GET /endpoints/by-event - Should return HTTP 400 when event parameter is missing or blank")
    void testFindUrlsByEvent_BlankEvent_ReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/endpoints/by-event")
                        .param("event", ""))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/endpoints/by-event"))
                .andExpect(status().isBadRequest());
    }
}

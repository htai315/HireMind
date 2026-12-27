package com.hiremind;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.flyway.enabled=false")
@AutoConfigureMockMvc
class HealthTest {
    @Autowired MockMvc http;
    @MockitoBean JdbcTemplate db;

    @Test
    void readyWhenVectorAvailable() throws Exception {
        when(db.queryForObject(anyString(), eq(Boolean.class))).thenReturn(true);
        http.perform(get("/api/v1/health"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"))
            .andExpect(jsonPath("$.database").value("UP"));
    }

    @Test
    void missingExtensionIsNotReady() throws Exception {
        when(db.queryForObject(anyString(), eq(Boolean.class))).thenReturn(false);
        http.perform(get("/api/v1/health")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void databaseFailureDoesNotExposeDetails() throws Exception {
        when(db.queryForObject(anyString(), eq(Boolean.class)))
            .thenThrow(new DataAccessResourceFailureException("private connection details"));
        http.perform(get("/api/v1/health"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(content().json("{\"status\":\"DOWN\",\"database\":\"DOWN\"}"))
            .andExpect(jsonPath("$.message").doesNotExist());
    }
}

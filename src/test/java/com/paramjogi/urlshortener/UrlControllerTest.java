package com.paramjogi.urlshortener;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UrlControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UrlMappingRepository repository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shortenReturnsCreatedWithShortUrl() throws Exception {
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/some/long/path\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(matchesPattern("[a-zA-Z0-9]{7}")))
                .andExpect(jsonPath("$.shortUrl")
                        .value(matchesPattern("http://localhost:8080/[a-zA-Z0-9]{7}")))
                .andExpect(jsonPath("$.originalUrl")
                        .value("https://www.example.com/some/long/path"));
    }

    @Test
    void shortenWithCustomCodeUsesIt() throws Exception {
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/\", \"customCode\": \"my-link\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("my-link"))
                .andExpect(jsonPath("$.shortUrl").value("http://localhost:8080/my-link"));
    }

    @Test
    void shortenWithTakenCustomCodeReturnsConflict() throws Exception {
        String body = "{\"url\": \"https://www.example.com/\", \"customCode\": \"taken\"}";
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void shortenWithInvalidCustomCodeReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/\", \"customCode\": \"no spaces\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void shortenRejectsInvalidUrl() throws Exception {
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"ftp://example.com/file\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void shortenRejectsSelfUrl() throws Exception {
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"http://localhost:8080/abc1234\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void redirectReturns302AndCountsClicks() throws Exception {
        String body = mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/landing\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String code = objectMapper.readTree(body).get("code").asText();

        mockMvc.perform(get("/" + code))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://www.example.com/landing"));

        mockMvc.perform(get("/api/urls/" + code + "/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clickCount").value(1));
    }

    @Test
    void shortenWithExpiryReturnsExpiresAtInStats() throws Exception {
        String body = mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/\", \"expiresInDays\": 30}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String code = objectMapper.readTree(body).get("code").asText();

        mockMvc.perform(get("/api/urls/" + code + "/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresAt").exists());
    }

    @Test
    void shortenWithNonPositiveExpiryReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/\", \"expiresInDays\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void deleteRemovesLink() throws Exception {
        String body = mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String code = objectMapper.readTree(body).get("code").asText();

        mockMvc.perform(delete("/api/urls/" + code))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/urls/" + code + "/stats"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/" + code))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteUnknownCodeReturns404() throws Exception {
        mockMvc.perform(delete("/api/urls/unknown1"))
                .andExpect(status().isNotFound());
    }

    @Test
    void listReturnsLinksNewestFirst() throws Exception {
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/first\", \"customCode\": \"first-link\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/second\", \"customCode\": \"second-link\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/urls"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.links[0].code").value("second-link"))
                .andExpect(jsonPath("$.links[1].code").value("first-link"))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.page").value(0));
    }

    @Test
    void listHonorsPageSize() throws Exception {
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/one\", \"customCode\": \"link-one\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/two\", \"customCode\": \"link-two\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/urls?page=0&size=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.links.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void listRejectsInvalidPagination() throws Exception {
        mockMvc.perform(get("/api/urls?page=-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
        mockMvc.perform(get("/api/urls?size=0"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/urls?size=101"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void redirectUnknownCodeReturns404() throws Exception {
        mockMvc.perform(get("/unknown1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void statsUnknownCodeReturns404() throws Exception {
        mockMvc.perform(get("/api/urls/unknown1/stats"))
                .andExpect(status().isNotFound());
    }

    @Test
    void topLinksReturnsMostClickedFirst() throws Exception {
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/quiet\", \"customCode\": \"top-quiet\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/popular\", \"customCode\": \"top-busy\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/top-busy")).andExpect(status().isFound());
        mockMvc.perform(get("/top-busy")).andExpect(status().isFound());
        mockMvc.perform(get("/top-quiet")).andExpect(status().isFound());

        mockMvc.perform(get("/api/urls/top"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("top-busy"))
                .andExpect(jsonPath("$[0].clickCount").value(2))
                .andExpect(jsonPath("$[1].code").value("top-quiet"));
    }

    @Test
    void topLinksRejectsOutOfRangeLimit() throws Exception {
        mockMvc.perform(get("/api/urls/top?limit=0")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/urls/top?limit=101")).andExpect(status().isBadRequest());
    }

    @Test
    void searchReturnsMatchingLinks() throws Exception {
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/alpha\", \"customCode\": \"search-one\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/beta\", \"customCode\": \"other-two\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/urls/search?q=search"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.links.length()").value(1))
                .andExpect(jsonPath("$.links[0].code").value("search-one"));
    }

    @Test
    void searchRejectsBlankQuery() throws Exception {
        mockMvc.perform(get("/api/urls/search?q=%20"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateExpirySetsExpiryInStats() throws Exception {
        String body = mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String code = objectMapper.readTree(body).get("code").asText();

        mockMvc.perform(patch("/api/urls/" + code)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresInDays\": 30}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresAt").exists());

        mockMvc.perform(get("/api/urls/" + code + "/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresAt").exists());
    }

    @Test
    void updateExpiryRejectsNonPositiveDays() throws Exception {
        String body = mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String code = objectMapper.readTree(body).get("code").asText();

        mockMvc.perform(patch("/api/urls/" + code)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresInDays\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void updateExpiryUnknownCodeReturns404() throws Exception {
        mockMvc.perform(patch("/api/urls/unknown1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresInDays\": 30}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void deactivateStopsRedirects() throws Exception {
        String body = mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String code = objectMapper.readTree(body).get("code").asText();

        mockMvc.perform(post("/api/urls/" + code + "/deactivate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresAt").exists());

        mockMvc.perform(get("/" + code))
                .andExpect(status().isNotFound());
    }

    @Test
    void deactivateUnknownCodeReturns404() throws Exception {
        mockMvc.perform(post("/api/urls/unknown1/deactivate"))
                .andExpect(status().isNotFound());
    }

    @Test
    void purgeExpiredDeletesOnlyExpiredLinks() throws Exception {
        repository.save(new UrlMapping("gone-link",
                "https://www.example.com/gone", Instant.now().minusSeconds(3600)));
        mockMvc.perform(post("/api/urls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\": \"https://www.example.com/live\", \"customCode\": \"live-link\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/urls/expired"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(1));

        assertThat(repository.findByCode("gone-link")).isEmpty();
        assertThat(repository.findByCode("live-link")).isPresent();
    }
}

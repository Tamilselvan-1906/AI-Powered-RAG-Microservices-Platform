package com.example.AI_microservices;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(DeterministicEmbeddingModel.Config.class)
class ApiIntegrationTest {

    @LocalServerPort
    private int port;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final HttpClient http = HttpClient.newHttpClient();

    private record ApiResponse(int status, String body) {
        JsonNode json(ObjectMapper mapper) throws Exception {
            return body == null || body.isBlank() ? mapper.createObjectNode() : mapper.readTree(body);
        }
    }

    private ApiResponse get(String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return new ApiResponse(response.statusCode(), response.body());
    }

    private ApiResponse post(String path, String json, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return new ApiResponse(response.statusCode(), response.body());
    }

    private String register(String username) throws Exception {
        ApiResponse response = post("/api/auth/register", """
                {"username":"%s","password":"Password1"}
                """.formatted(username), null);
        assertThat(response.status()).isEqualTo(201);
        return response.json(objectMapper).get("token").asText();
    }

    @Test
    void healthIsPublicAndProtectedEndpointsRequireJwt() throws Exception {
        ApiResponse health = get("/api/health", null);
        assertThat(health.status()).isEqualTo(200);
        assertThat(health.json(objectMapper).get("status").asText()).isEqualTo("UP");
        assertThat(health.json(objectMapper).at("/auth/required").asBoolean()).isTrue();

        assertThat(get("/api/query/history", null).status()).isEqualTo(401);
        assertThat(get("/api/events", null).status()).isEqualTo(401);
        assertThat(get("/api/query/history", "not-a-jwt").status()).isEqualTo(401);
    }

    @Test
    void registrationRejectsDuplicatesAndWeakPasswords() throws Exception {
        String username = "dup_" + UUID.randomUUID().toString().substring(0, 8);
        register(username);

        assertThat(post("/api/auth/register", """
                {"username":"%s","password":"Password1"}
                """.formatted(username), null).status()).isEqualTo(409);

        ApiResponse weak = post("/api/auth/register", """
                {"username":"weak_%s","password":"short"}
                """.formatted(UUID.randomUUID().toString().substring(0, 8)), null);
        assertThat(weak.status()).isEqualTo(400);
        assertThat(weak.json(objectMapper).at("/errors/password").asText()).isNotBlank();

        assertThat(post("/api/auth/login", """
                {"username":"%s","password":"WrongPass1"}
                """.formatted(username), null).status()).isEqualTo(401);
    }

    @Test
    void loginReturnsTokenForRegisteredUser() throws Exception {
        String username = "login_" + UUID.randomUUID().toString().substring(0, 8);
        register(username);

        ApiResponse login = post("/api/auth/login", """
                {"username":"%s","password":"Password1"}
                """.formatted(username), null);
        assertThat(login.status()).isEqualTo(200);
        assertThat(login.json(objectMapper).get("token").asText()).isNotBlank();

        ApiResponse me = get("/api/auth/me", login.json(objectMapper).get("token").asText());
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.json(objectMapper).get("username").asText()).isEqualTo(username);
    }

    @Test
    void ingestQueryHistoryAndEventsFlow() throws Exception {
        String username = "flow_" + UUID.randomUUID().toString().substring(0, 8);
        String token = register(username);
        String sourceId = "test-" + UUID.randomUUID() + ".md";

        ApiResponse ingest = post("/api/ingest", """
                {"sourceId":"%s","content":"The ACME Cloud refund window is 14 days from purchase. Refunds return to the original payment method."}
                """.formatted(sourceId), token);
        assertThat(ingest.status()).isEqualTo(200);
        assertThat(ingest.json(objectMapper).get("sourceId").asText()).isEqualTo(sourceId);
        assertThat(ingest.json(objectMapper).get("chunksCreated").asInt()).isEqualTo(1);
        assertThat(ingest.json(objectMapper).get("status").asText()).isEqualTo("ingested");

        // Re-ingesting the same source replaces it rather than duplicating.
        ApiResponse reingest = post("/api/ingest", """
                {"sourceId":"%s","content":"The ACME Cloud refund window is 30 days from purchase for annual plans."}
                """.formatted(sourceId), token);
        assertThat(reingest.status()).isEqualTo(200);
        assertThat(reingest.json(objectMapper).get("status").asText()).isEqualTo("updated");
        assertThat(reingest.json(objectMapper).get("replaced").asBoolean()).isTrue();

        ApiResponse documents = get("/api/documents", token);
        assertThat(documents.status()).isEqualTo(200);
        boolean found = false;
        for (JsonNode document : documents.json(objectMapper).get("documents")) {
            found |= sourceId.equals(document.get("sourceId").asText());
        }
        assertThat(found).isTrue();

        String conversationId = "conv-" + UUID.randomUUID();
        ApiResponse query = post("/api/query", """
                {"query":"What is the refund window?","conversationId":"%s"}
                """.formatted(conversationId), token);
        assertThat(query.status()).isEqualTo(200);
        JsonNode queryJson = query.json(objectMapper);
        assertThat(queryJson.get("conversationId").asText()).isEqualTo(conversationId);
        assertThat(queryJson.get("answer").asText()).isNotBlank();
        assertThat(queryJson.get("intentUsed").asText()).isEqualTo("RAG_QUERY");
        assertThat(queryJson.at("/sources/0/sourceId").asText()).isEqualTo(sourceId);

        ApiResponse conversation = get("/api/query/history/" + conversationId, token);
        assertThat(conversation.status()).isEqualTo(200);
        assertThat(conversation.json(objectMapper).get(0).get("username").asText()).isEqualTo(username);

        ApiResponse history = get("/api/query/history?page=0&size=10", token);
        assertThat(history.status()).isEqualTo(200);
        assertThat(history.json(objectMapper).get("totalItems").asLong()).isEqualTo(1);
        assertThat(history.json(objectMapper).at("/items/0/conversationId").asText()).isEqualTo(conversationId);

        ApiResponse events = get("/api/events", token);
        assertThat(events.status()).isEqualTo(200);
        assertThat(events.json(objectMapper).get("transport").asText()).isEqualTo("local");
        assertThat(events.json(objectMapper).get("events").size()).isGreaterThan(0);

        ApiResponse retrieval = get("/api/query/test-retrieval?query=refund%20window", token);
        assertThat(retrieval.status()).isEqualTo(200);
        assertThat(retrieval.json(objectMapper).at("/sources/0/sourceId").asText()).isEqualTo(sourceId);
    }

    @Test
    void historyIsScopedToTheAuthenticatedUser() throws Exception {
        String alice = register("alice_" + UUID.randomUUID().toString().substring(0, 8));
        String bob = register("bob_" + UUID.randomUUID().toString().substring(0, 8));

        assertThat(post("/api/query", """
                {"query":"Hello there"}
                """, alice).status()).isEqualTo(200);

        assertThat(get("/api/query/history", bob).json(objectMapper).get("totalItems").asLong()).isZero();
        assertThat(get("/api/query/history", alice).json(objectMapper).get("totalItems").asLong()).isEqualTo(1);
    }

    @Test
    void queryValidationRejectsBlankInput() throws Exception {
        String token = register("valid_" + UUID.randomUUID().toString().substring(0, 8));
        ApiResponse response = post("/api/query", """
                {"query":"   "}
                """, token);
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json(objectMapper).at("/errors/query").asText()).isNotBlank();
    }
}

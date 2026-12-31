package egovframework.com;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.net.CookieManager;
import java.net.http.HttpClient;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "springdoc.api-docs.enabled=true",
        "datasource.url=jdbc:hsqldb:mem:modulithJson;shutdown=true",
        "datasource.driver-class-name=org.hsqldb.jdbc.JDBCDriver",
        "datasource.username=sa", "datasource.password=",
        "spring.sql.init.schema-locations=classpath:db/hsql/com_DDL_hsql.sql",
        "spring.sql.init.data-locations=classpath:db/hsql/com_DML_hsql.sql",
        "file.ck.upload-dir=target/json-contract/ckeditor", "file.board.upload-dir=target/json-contract/board",
        "opensearch.synclog.enabled=false", "app.search-config-path=", "EGOV_LOG_LEVEL=info"
})
@DirtiesContext
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ModulithJsonContractTests {

    private static final String COMMENTS = "/cop/brd/selectCommentList";
    private RestClient client;
    private String csrf;

    @BeforeAll
    void logInAndPrepareComments(@LocalServerPort int port, @Autowired JdbcTemplate jdbc) {
        String password = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO MSATNUSERINFO (ESNTL_ID, USER_ID, PASSWORD, USER_SE, USER_NM, USER_STTUS)
                VALUES ('USRCNFRM_JSON0000001', 'jsonadmin', ?, 'USR', '계약 관리자', 'P')
                """, new BCryptPasswordEncoder().encode(password));
        jdbc.update("""
                INSERT INTO MSATNEMPLYRSCRTYESTBS (SCRTY_DTRMN_TRGET_ID, AUTHOR_CODE)
                VALUES ('USRCNFRM_JSON0000001', 'ROLE_ADMIN')
                """);
        jdbc.update("""
                INSERT INTO COMTNBBS (NTT_ID, BBS_ID, USE_AT, FRST_REGIST_PNTTM, FRST_REGISTER_ID)
                VALUES (91901, 'BBSMSTR_000000000001DEFAULTBBS', 'Y', CURRENT_TIMESTAMP, 'USRCNFRM_JSON0000001')
                """);
        jdbc.update("""
                INSERT INTO COMTNCOMMENT (NTT_ID, BBS_ID, ANSWER_NO, WRTER_NM, ANSWER, USE_AT,
                                         FRST_REGIST_PNTTM, FRST_REGISTER_ID)
                VALUES (91901, 'BBSMSTR_000000000001DEFAULTBBS', 31, '김한글', '첫 댓글입니다.', 'Y',
                        TIMESTAMP '2026-05-06 12:34:56', 'USRCNFRM_JSON0000001')
                """);

        jdbc.update("""
                INSERT INTO COMTNBBS (NTT_ID, BBS_ID, NTT_NO, NTT_SJ, NTT_CN, ANSWER_AT, PARNTSCTT_NO, ANSWER_LC,
                                      SORT_ORDR, RDCNT, USE_AT, FRST_REGIST_PNTTM, FRST_REGISTER_ID)
                VALUES (91902, 'BBSMSTR_000000000001DEFAULTBBS', 1, '삭제할 글', '본문', 'N', 0, 0, 1, 0,
                        'Y', CURRENT_TIMESTAMP, 'USRCNFRM_JSON0000001')
                """);

        HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        client = RestClient.builder().baseUrl("http://127.0.0.1:" + port)
                .requestFactory(new JdkClientHttpRequestFactory(http)).defaultHeader("Accept-Language", "ko").build();
        var form = new LinkedMultiValueMap<String, String>();
        form.add("username", "USRjsonadmin");
        form.add("password", password);
        form.add("_csrf", csrfFrom("/uat/uia/loginView"));
        var login = client.post().uri("/uat/uia/actionLogin").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().toBodilessEntity();
        assertThat(login.getHeaders().getLocation().getPath()).isEqualTo("/");
        csrf = csrfFrom("/sym/ccm/cca/cmmnCodeListView");
    }

    private String csrfFrom(String path) {
        String html = client.get().uri(path).retrieve().body(String.class);
        return Jsoup.parse(html).expectFirst("meta[name=_csrf]").attr("content");
    }

    @Test
    void generatedOpenApiDescribesOwnershipFileAndSearchOperations() {
        JsonNode docs = json(client.get().uri("/v3/api-docs"), HttpStatus.OK);
        assertThat(docs.path("openapi").asString()).startsWith("3.");
        assertThat(docs.at("/info/title").asString()).isEqualTo("Open Search 연동 API Document");
        JsonNode paths = docs.path("paths");
        JsonNode ownership = paths.path("/{module}/{group}/{component}/ownershipCheck").path("post");
        assertThat(ownership.at("/requestBody/content/application~1json/schema/type").asString())
                .as("소유권 확인 요청 %s", ownership).isEqualTo("object");
        assertThat(ownership.at("/responses/200/content").isObject()).isTrue();
        JsonNode files = paths.path("/cop/brd/selectFileInfs").at("/post/responses/200/content/*~1*/schema");
        assertThat(files.path("type").asString()).isEqualTo("array");
        assertThat(files.at("/items/$ref").asString()).isEqualTo("#/components/schemas/FileVO");
        JsonNode fields = docs.at("/components/schemas/FileVO/properties");
        assertThat(fields.at("/orignlFileNm/type").asString()).isEqualTo("string");
        assertThat(fields.at("/fileSize/format").asString()).isEqualTo("int64");
        JsonNode search = paths.path("/ext/ops/deleteIndex/{indexName}").path("post");
        assertThat(search.path("summary").asString()).isEqualTo("인덱스 삭제");
        assertThat(search.at("/parameters/0/name").asString()).isEqualTo("indexName");
        assertThat(search.at("/parameters/0/in").asString()).isEqualTo("path");
    }

    @Test
    void ownershipCheckReturnsBooleanAndLocalizedDenialForAnotherUsersSurvey() {
        JsonNode body = json(post("/uss/olp/qmc/ownershipCheck", """
                {"resource":"qestnrInfo","qestnrId":"QMANAGE_000000000001"}
                """), HttpStatus.OK);
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("owner", "message");
        assertThat(body.path("owner").isBoolean()).isTrue();
        assertThat(body.path("owner").booleanValue()).isFalse();
        assertThat(body.path("message").asString()).isEqualTo("등록자만 수정·삭제할 수 있습니다.");
    }

    @Test
    void commentListReturnsKoreanTextDatesAndPageMetadata() {
        JsonNode body = json(post(COMMENTS, """
                {"bbsId":"BBSMSTR_000000000001DEFAULTBBS","nttId":91901,"pageIndex":1}
                """), HttpStatus.OK);
        assertThat(body.path("pagination").isString()).isTrue();
        assertThat(body.path("lineNumber").isIntegralNumber()).isTrue();
        assertThat(body.path("lineNumber").intValue()).isZero();
        JsonNode page = body.path("response");
        assertThat(page.path("totalElements").intValue()).isOne();
        assertThat(page.path("content").size()).isOne();
        JsonNode comment = page.at("/content/0");
        assertThat(comment.path("answerNo").longValue()).isEqualTo(31L);
        assertThat(comment.path("wrterNm").asString()).isEqualTo("김한글");
        assertThat(comment.path("answer").asString()).isEqualTo("첫 댓글입니다.");
        assertThat(comment.path("frstRegistPnttm").asString()).isEqualTo("2026-05-06T12:34:56");
        assertThat(comment.path("lastUpdtPnttm").isNull()).isTrue();
        assertThat(comment.has("password")).isFalse();
    }

    // 게시글 상세 화면(boardDetail.html)은 필요한 필드만 보냅니다. 생략한 필드 때문에 요청이 거절되면 안 됩니다.
    @Test
    void satisfactionScreenRequestsOmitUnusedFields() {
        String article = "\"bbsId\":\"BBSMSTR_000000000001DEFAULTBBS\",\"nttId\":\"91901\"";
        assertThat(text(post("/cop/brd/insertStsfdg", "{" + article + ",\"stsfdgCn\":\"도움이 됐습니다.\",\"stsfdg\":\"4\"}")))
                .isEqualTo("등록이 완료되었습니다.");
        JsonNode list = json(post("/cop/brd/selectStsfdgList", "{" + article + ",\"pageIndex\":1}"), HttpStatus.OK);
        assertThat(list.at("/response/totalElements").intValue()).isOne();
        JsonNode saved = list.at("/response/content/0");
        assertThat(saved.path("stsfdgCn").asString()).isEqualTo("도움이 됐습니다.");
        assertThat(saved.path("stsfdg").intValue()).isEqualTo(4);
        assertThat(saved.has("password")).isFalse();
        assertThat(text(post("/cop/brd/deleteStsfdg", "{" + article + ",\"stsfdgNo\":\"" + saved.path("stsfdgNo").asString() + "\"}")))
                .isEqualTo("삭제되었습니다.");
        list = json(post("/cop/brd/selectStsfdgList", "{" + article + ",\"pageIndex\":1}"), HttpStatus.OK);
        assertThat(list.at("/response/totalElements").intValue()).isZero();
    }

    @Test
    void articleDeletionScreenSendsOnlyIdentifiers() {
        assertThat(text(post("/cop/brd/deleteBoard", """
                {"bbsId":"BBSMSTR_000000000001DEFAULTBBS","nttId":"91902"}
                """))).isEqualTo("게시글이 삭제되었습니다.");
    }

    @Test
    void nullAndEmptyPagingNumbersKeepPrimitiveDefaults() {
        for (String empty : new String[]{"null", "\"\""}) {
            JsonNode body = json(post(COMMENTS, """
                    {"bbsId":"BBSMSTR_000000000001DEFAULTBBS","nttId":91901,"pageIndex":1,"recordCountPerPage":%s}
                    """.formatted(empty)), HttpStatus.OK);
            assertThat(body.at("/response/totalElements").intValue()).isOne();
        }
    }

    @Test
    void invalidPageReturnsLocalizedBadRequest() {
        JsonNode error = json(post(COMMENTS, "{\"pageIndex\":0}"), HttpStatus.BAD_REQUEST);
        assertThat(error.propertyNames()).containsExactlyInAnyOrder("timestamp", "status", "error", "message", "path");
        assertThat(error.path("status").intValue()).isEqualTo(400);
        assertThat(error.path("error").asString()).isEqualTo("Bad Request");
        assertThat(error.path("message").asString()).isEqualTo("요청 값이 올바르지 않습니다.");
        assertThat(error.path("path").asString()).isEqualTo(COMMENTS);
        assertThat(error.path("timestamp").isString()).isTrue();
        OffsetDateTime.parse(error.path("timestamp").asString());
    }

    @Test
    void unreadableJsonReturnsServletErrorJson() {
        assertServletError(post(COMMENTS, "{\"nttId\":\"잘못된 번호\"}"), HttpStatus.BAD_REQUEST);
    }

    @Test
    void unsupportedMethodReturnsServletErrorJson() {
        assertServletError(client.get().uri(COMMENTS), HttpStatus.METHOD_NOT_ALLOWED);
    }

    private void assertServletError(RestClient.RequestHeadersSpec<?> request, HttpStatus status) {
        JsonNode error = json(request, status);
        assertThat(error.propertyNames()).containsExactlyInAnyOrder("timestamp", "status", "error", "path");
        assertThat(error.path("status").intValue()).isEqualTo(status.value());
        assertThat(error.path("error").asString()).isEqualTo(status.getReasonPhrase());
        assertThat(error.path("path").asString()).isEqualTo(COMMENTS);
        // Jackson 3 기본값은 같은 시각을 Z로 씁니다. 기존 소비자가 받던 표기를 유지합니다.
        assertThat(error.path("timestamp").asString()).endsWith("+00:00");
    }

    private RestClient.RequestHeadersSpec<?> post(String path, String body) {
        return client.post().uri(path).header("X-CSRF-TOKEN", csrf).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    private String text(RestClient.RequestHeadersSpec<?> request) {
        return request.exchange((req, response) -> {
            String body = response.bodyTo(String.class);
            assertThat(response.getStatusCode()).as(body).isEqualTo(HttpStatus.OK);
            return body;
        });
    }

    private JsonNode json(RestClient.RequestHeadersSpec<?> request, HttpStatus status) {
        return request.accept(MediaType.APPLICATION_JSON).exchange((req, response) -> {
            assertThat(response.getStatusCode()).isEqualTo(status);
            assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
            return response.bodyTo(JsonNode.class);
        });
    }
}

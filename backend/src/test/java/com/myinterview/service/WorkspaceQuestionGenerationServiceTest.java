package com.myinterview.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.integration.UserLlmClientService;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;

class WorkspaceQuestionGenerationServiceTest {
    @Test
    void rejectsQuestionCountMismatchBeforeCreatingQuestionSet() {
        JdbcDataSource dataSource = dataSource();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        insertDocument(jdbc, "short JD");

        WorkspaceAccessService access = mock(WorkspaceAccessService.class);
        WorkspaceDataSourceManager dataSources = mock(WorkspaceDataSourceManager.class);
        UserLlmClientService llm = mock(UserLlmClientService.class);
        when(dataSources.require("ws")).thenReturn(dataSource);
        when(llm.complete(eq(7L), anyString())).thenReturn(question("only one"));
        WorkspaceQuestionGenerationService service = new WorkspaceQuestionGenerationService(
                dataSources, access, llm, new ObjectMapper());

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.generate("ws", 7L, 2));

        assertTrue(error.getMessage().contains("数量与请求数量不一致"));
        assertEquals(0, jdbc.queryForObject("select count(*) from question_sets", Integer.class));
    }

    @Test
    void truncatesLargeDocumentContextAndGeneratesRequestedQuestionCount() {
        JdbcDataSource dataSource = dataSource();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        String longDocument = "岗位资料".repeat(12_000);
        insertDocument(jdbc, longDocument);

        WorkspaceAccessService access = mock(WorkspaceAccessService.class);
        WorkspaceDataSourceManager dataSources = mock(WorkspaceDataSourceManager.class);
        UserLlmClientService llm = mock(UserLlmClientService.class);
        when(dataSources.require("ws")).thenReturn(dataSource);
        when(llm.complete(eq(7L), anyString())).thenReturn(question("one requested question"));
        WorkspaceQuestionGenerationService service = new WorkspaceQuestionGenerationService(
                dataSources, access, llm, new ObjectMapper());

        var result = service.generate("ws", 7L, 1);

        assertEquals(1, result.get("count"));
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(llm).complete(eq(7L), prompt.capture());
        assertTrue(prompt.getValue().contains("[document truncated]"));
        assertTrue(prompt.getValue().length() < 31_000);
    }

    private JdbcDataSource dataSource() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:workspace-question-" + java.util.UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("create table documents (id bigint primary key, workspace_id varchar(36), document_type varchar(32), extracted_text clob, created_at timestamp default current_timestamp)");
        jdbc.execute("create table question_sets (id bigint auto_increment primary key, workspace_id varchar(36), name varchar(200), status varchar(24), created_by bigint)");
        jdbc.execute("create table questions (id bigint auto_increment primary key, question_set_id bigint, title varchar(1000), question_type varchar(32), difficulty varchar(24), reference_answer clob, follow_up_questions clob, source_citations clob, created_by bigint)");
        return dataSource;
    }

    private void insertDocument(JdbcTemplate jdbc, String content) {
        jdbc.update("insert into documents (id, workspace_id, document_type, extracted_text) values (1, 'ws', 'JD', ?)", content);
    }

    private String question(String title) {
        return "[{\"title\":\"" + title + "\",\"questionType\":\"TECHNICAL\",\"difficulty\":\"INTERMEDIATE\",\"referenceAnswer\":\"reference\",\"followUps\":[],\"sourceCitations\":[{\"documentId\":1,\"documentType\":\"JD\"}]}]";
    }
}

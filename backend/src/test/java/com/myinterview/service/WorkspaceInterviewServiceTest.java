package com.myinterview.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.domain.WorkspaceInterviewModels.StartRequest;
import com.myinterview.integration.UserLlmClientService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorkspaceInterviewServiceTest {
    @Test
    void viewerCannotStartWorkspaceInterview() {
        WorkspaceAccessService access = mock(WorkspaceAccessService.class);
        WorkspaceDataSourceManager dataSources = mock(WorkspaceDataSourceManager.class);
        WorkspaceInterviewService service = new WorkspaceInterviewService(dataSources, access,
                mock(UserLlmClientService.class), new ObjectMapper(), Clock.systemUTC());
        var member = new com.myinterview.repository.WorkspaceMapper.MemberRow();
        member.setRoleCode("VIEWER");
        member.setStatus("ACTIVE");
        when(access.requireMember("ws", 7L)).thenReturn(member);

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.start("ws", 7L, new StartRequest(1L, List.of(2L), null, null, "INTERMEDIATE")));
    }

    @Test
    void invalidDifficultyIsRejectedBeforeOpeningDatasource() {
        WorkspaceAccessService access = mock(WorkspaceAccessService.class);
        WorkspaceDataSourceManager dataSources = mock(WorkspaceDataSourceManager.class);
        WorkspaceInterviewService service = new WorkspaceInterviewService(dataSources, access,
                mock(UserLlmClientService.class), new ObjectMapper(), Clock.systemUTC());
        var member = new com.myinterview.repository.WorkspaceMapper.MemberRow();
        member.setRoleCode("EDITOR");
        member.setStatus("ACTIVE");
        when(access.requireMember("ws", 7L)).thenReturn(member);

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> service.start("ws", 7L, new StartRequest(1L, List.of(2L), null, null, "IMPOSSIBLE")));
    }
}

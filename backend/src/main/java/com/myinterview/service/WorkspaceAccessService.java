package com.myinterview.service;

import com.myinterview.repository.WorkspaceMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

@Service
public class WorkspaceAccessService {
    private final WorkspaceMapper mapper;

    public WorkspaceAccessService(WorkspaceMapper mapper) { this.mapper = mapper; }

    public WorkspaceMapper.MemberRow requireMember(String workspaceId, Long userId) {
        WorkspaceMapper.MemberRow member = mapper.findMember(workspaceId, userId);
        if (member == null || !"ACTIVE".equalsIgnoreCase(member.getStatus())) {
            throw new AccessDeniedException("workspace access denied");
        }
        return member;
    }

    public void requireWrite(String workspaceId, Long userId) {
        WorkspaceMapper.MemberRow member = requireMember(workspaceId, userId);
        if (!"WORKSPACE_OWNER".equals(member.getRoleCode()) && !"EDITOR".equals(member.getRoleCode())) {
            throw new AccessDeniedException("workspace write permission required");
        }
    }

    public void requireManage(String workspaceId, Long userId) {
        WorkspaceMapper.MemberRow member = requireMember(workspaceId, userId);
        if (!"WORKSPACE_OWNER".equals(member.getRoleCode())) {
            throw new AccessDeniedException("workspace manage permission required");
        }
    }
}

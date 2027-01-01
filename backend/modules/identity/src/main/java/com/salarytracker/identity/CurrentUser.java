package com.salarytracker.identity;

import com.salarytracker.platform.AuthenticatedUser;

import java.util.Set;

public record CurrentUser(long id, String username, String nickname, Set<String> authorities)
        implements AuthenticatedUser {
}

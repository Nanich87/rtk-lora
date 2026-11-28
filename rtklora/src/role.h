#pragma once

// Runtime role (base / rover), stored in NVS. One firmware image serves both.
enum Role {
    ROLE_BASE = 0,
    ROLE_ROVER = 1
};

Role roleLoad();
const char *roleName(Role r);
// Handles "role", "role base", "role rover". Saves and reboots when the role changes.
bool roleCommand(const char *s);

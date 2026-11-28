#include <Arduino.h>
#include <Preferences.h>
#include "role.h"
#include "console.h"
#include "ble.h"

#ifndef ROLE_DEFAULT
#define ROLE_DEFAULT ROLE_ROVER
#endif

static Role current = (Role)ROLE_DEFAULT;

Role roleLoad() {
    Preferences p;
    p.begin("rtkrole", true);
    current = (Role)p.getUChar("role", ROLE_DEFAULT);
    p.end();
    if (current != ROLE_BASE && current != ROLE_ROVER) {
        current = (Role)ROLE_DEFAULT;
    }
    return current;
}

const char *roleName(Role r) {
    return r == ROLE_BASE ? "base" : "rover";
}

bool roleCommand(const char *s) {
    if (strncmp(s, "role", 4) || (s[4] && s[4] != ' ')) {
        return false;
    }
    const char *a = s + 4;
    while (*a == ' ') {
        a++;
    }
    if (!*a) {
        Con.printf("# role %s\n", roleName(current));
        return true;
    }
    Role r;
    if (!strcmp(a, "base")) {
        r = ROLE_BASE;
    }
    else if (!strcmp(a, "rover")) {
        r = ROLE_ROVER;
    }
    else {
        Con.println("# role: base or rover");
        return true;
    }
    if (r == current) {
        Con.printf("# role already %s\n", roleName(r));
        return true;
    }
    Preferences p;
    p.begin("rtkrole", false);
    p.putUChar("role", r);
    p.end();
    Con.printf("# role set to %s, restarting\n", roleName(r));
    uint32_t t0 = millis();
    while (millis() - t0 < 600) {
        bleLoop();
        delay(20);
    }  // let the reply reach the phone
    Serial.flush();
    ESP.restart();
    return true;
}

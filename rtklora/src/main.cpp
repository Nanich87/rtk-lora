// Single firmware image; the role (base/rover) comes from NVS, see role.cpp.
#include <Arduino.h>
#include "role.h"
void baseSetup();
void baseLoop();
void roverSetup();
void roverLoop();
static Role role;

void setup() {
    role = roleLoad();
    if (role == ROLE_BASE) {
        baseSetup();
    }
    else {
        roverSetup();
    }
}

void loop() {
    if (role == ROLE_BASE) {
        baseLoop();
    }
    else {
        roverLoop();
    }
}

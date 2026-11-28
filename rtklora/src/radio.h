#pragma once
#include <RadioLib.h>
#include <SPI.h>
#include "config.h"
extern SX1276 radio;
extern volatile bool radioIrq;
// Common link setup; returns RadioLib state (0 = OK)
int radioBegin();

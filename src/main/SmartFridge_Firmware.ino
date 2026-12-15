// Wreighphrydgeyrreightyr firmware with Wi-Fi setup over Bluetooth (BLE) and USB serial.
// Every reading is sent together with a PRODUCT KEY. The website uses that key to find which
// account owns this fridge, so the data lands in the right account.
// Wi-Fi name, password and server are stored in flash (Preferences), so you
// never have to re-upload the firmware when the network or laptop IP changes.
//
// Written for Arduino-ESP32 core 4.x (new BLE library, #include <BLE.h>).
//
// Arduino IDE: Tools > Board > ESP32 Dev Module
//              Tools > Partition Scheme > "Huge APP (3MB No OTA/1MB SPIFFS)"
//              (Wi-Fi + BLE together do not fit the default partition)

#include <WiFi.h>
#include <HTTPClient.h>
#include <OneWire.h>
#include <DallasTemperature.h>
#include <Preferences.h>
#include <BLE.h>          // Arduino-ESP32 core 4.x Bluetooth library (replaces BLEDevice.h etc.)

// SETTINGS
// First-boot defaults. After the first setup they are replaced by what you
// saved over Bluetooth/USB. Leave the SSID empty to start with no Wi-Fi.
const char* DEFAULT_SSID   = "";
const char* DEFAULT_PASS   = "";
const char* DEFAULT_SERVER = ""; // e.g. "192.168.43.100" or a full URL
const char* DEVICE_ID      = "fridge01";
// Product key of THIS fridge (given to you when the key was created, e.g. "FR-A1B2-C3D4-E5F6-0789").
// Easier: leave it empty here and save it later with KEY=... over USB/Bluetooth. Each fridge needs its own key.
const char* DEFAULT_PRODUCT_KEY = "";
const char* SETUP_PIN      = "1234"; // CHANGE THIS. Needed for Bluetooth setup.

// PINS
const int PIN_TEMP   = 4;
const int PIN_REED   = 27;
const int PIN_LED_R  = 26;
const int PIN_LED_G  = 32;
const int PIN_LED_B  = 33;
const int PIN_BUZZER = 25;
const int PIN_MUTE   = 14;

// BEHAVIOUR
const float TEMP_LIMIT_C = 8.0;
const unsigned long TEMP_ALARM_AFTER_MS = 60000UL;
const unsigned long DOOR_ALARM_AFTER_MS = 60000UL;
const unsigned long SEND_EVERY_MS       = 5000UL;
const bool REED_HIGH_WHEN_OPEN = true;
const bool BUZZER_IS_PASSIVE   = false;

// Bluetooth setup window
const unsigned long SETUP_WINDOW_MS   = 300000UL; // 5 min after boot / button hold
const unsigned long WIFI_DOWN_OPEN_MS = 60000UL;  // Bluetooth also opens if Wi-Fi is down this long
const unsigned long LONG_PRESS_MS     = 3000UL;   // hold the mute button this long to open it

// Nordic UART Service UUIDs (works with the web page and with generic UART apps)
#define NUS_SERVICE "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
#define NUS_RX      "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"   // phone -> ESP32
#define NUS_TX      "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"   // ESP32 -> phone

OneWire oneWire(PIN_TEMP);
DallasTemperature sensors(&oneWire);
Preferences prefs;

// Saved configuration
String cfgSsid, cfgPass, cfgServer, cfgKey;
// Staged values (SSID=, PASS=, SERVER= commands), written by APPLY
String stSsid, stPass, stServer, stKey;
bool stSsidSet = false, stPassSet = false, stServerSet = false, stKeySet = false;

// What the server said about the product key: 0 = not tried yet, 1 = accepted, 2 = rejected
int keyState = 0;

// Network failure back-off: after failed POSTs wait longer instead of blocking the loop every 5 s
int sendFails = 0;
unsigned long nextSendAt = 0;

// Bluetooth PIN brute-force protection
uint8_t pinFails = 0;
bool pinLocked = false;
unsigned long pinLockUntil = 0;

float temperature = 0;
bool tempValid = false;
bool tempHigh = false;
unsigned long tempHighSince = 0;

bool doorOpen = false;
bool rawOpenLast = false;
unsigned long rawChangedAt = 0;
unsigned long doorOpenSince = 0;

bool muted = false;
bool sendNow = false;
unsigned long lastSend = 0;
unsigned long lastWifiTry = 0;
unsigned long lastScanAt = 0;

// Wi-Fi apply report
bool applyPending = false;
unsigned long applyAt = 0;
unsigned long wifiDownSince = 0;

// BLE state
BLECharacteristic txChar;                 // handle, empty until setupBle() runs
volatile bool bleConnected = false;
bool bleAuthed = false;
bool advertising = false;
unsigned long windowEnd = 0;
String bleBuf;
String bleQueue[8];
volatile int qHead = 0, qTail = 0;

// Helpers
void ledPin(int pin, bool on) {
  if (on) { pinMode(pin, OUTPUT); digitalWrite(pin, LOW); }
  else    { pinMode(pin, INPUT); }
}
void setLed(bool r, bool g, bool b) {
  ledPin(PIN_LED_R, r);
  ledPin(PIN_LED_G, g);
  ledPin(PIN_LED_B, b);
}

void driveBuzzer(bool on) {
  if (!BUZZER_IS_PASSIVE) { digitalWrite(PIN_BUZZER, on ? HIGH : LOW); return; }
  if (on) {
    for (int i = 0; i < 20; i++) {
      digitalWrite(PIN_BUZZER, HIGH); delayMicroseconds(250);
      digitalWrite(PIN_BUZZER, LOW);  delayMicroseconds(250);
    }
  } else {
    digitalWrite(PIN_BUZZER, LOW);
  }
}

bool readRawOpen() {
  bool high = (digitalRead(PIN_REED) == HIGH);
  return REED_HIGH_WHEN_OPEN ? high : !high;
}

// "192.168.43.100" -> full URL. A full http(s) URL is used as is.
String buildServerUrl(String s) {
  s.trim();
  if (s.length() == 0) return "";
  if (s.startsWith("http://") || s.startsWith("https://")) return s;
  if (s.indexOf(':') < 0) s += ":8080";
  return "http://" + s + "/Wreighphrydgeyrreightyr/api/readings";
}

// Product key: upper case letters, digits and '-', 8 to 40 characters (safe to put inside JSON)
String normalizeKey(String k) {
  k.trim();
  k.toUpperCase();
  return k;
}
bool keyLooksValid(const String& k) {
  if (k.length() < 8 || k.length() > 40) return false;
  for (size_t i = 0; i < k.length(); i++) {
    char c = k[i];
    if (!((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-')) return false;
  }
  return true;
}
// "FR-A1B2-C3D4-E5F6-0789" -> "FR-A1B2-****-0789" (the full key is never printed or sent over Bluetooth)
String maskKey(const String& k) {
  if (k.length() == 0) return "";
  if (k.length() <= 10) return "****";
  return k.substring(0, 7) + "-****-" + k.substring(k.length() - 4);
}

// Replies (go to USB serial and to the Bluetooth client)
void bleSend(const String& s) {
  if (!bleConnected || !txChar) return;
  for (size_t i = 0; i < s.length(); i += 20) {         // default BLE payload is 20 bytes
    String part = s.substring(i, i + 20);
    txChar.setValue((const uint8_t*)part.c_str(), part.length());
    txChar.notify();
    delay(12);
  }
}
void reply(const String& line) {
  String out = "@" + line + "\n";
  Serial.print(out);
  bleSend(out);
}

// Bluetooth
void openSetupWindow() {
  windowEnd = millis() + SETUP_WINDOW_MS;
  if (!advertising && !bleConnected) {
    BLE.startAdvertising();
    advertising = true;
    Serial.println("Bluetooth setup window OPEN");
  }
}

// Bluetooth callbacks. In core 4.x these are plain functions/lambdas instead of callback classes.
// They run on the Bluetooth task, so they only set flags and fill the command queue.
void onBleConnect(BLEServer&, const BLEConnInfo&) {
  bleConnected = true; bleAuthed = false; advertising = false;
  bleBuf = "";
}

void onBleDisconnect(BLEServer&, const BLEConnInfo&, uint8_t) {
  bleConnected = false; bleAuthed = false;
  unsigned long keep = millis() + 60000UL;              // time to reconnect
  if (keep > windowEnd) windowEnd = keep;
  BLE.startAdvertising();
  advertising = true;
}

void onBleWrite(BLECharacteristic& c, const BLEConnInfo&) {
  size_t len = 0;
  const uint8_t* v = c.getValue(&len);
  if (!v) return;
  for (size_t i = 0; i < len; i++) {
    char ch = (char)v[i];
    if (ch == '\n' || ch == '\r') {
      if (bleBuf.length()) {
        int next = (qTail + 1) % 8;
        if (next != qHead) { bleQueue[qTail] = bleBuf; qTail = next; }
        bleBuf = "";
      }
    } else if (bleBuf.length() < 200) {
      bleBuf += ch;
    }
  }
}

void setupBle() {
  uint64_t mac = ESP.getEfuseMac();
  char name[24];
  snprintf(name, sizeof(name), "SmartFridge-%02X%02X", (uint8_t)(mac >> 32), (uint8_t)(mac >> 40));
  if (!BLE.begin(String(name))) {
    Serial.println("Bluetooth start FAILED (USB setup still works)");
    return;
  }
  BLEServer server = BLE.createServer();
  server.advertiseOnDisconnect(false);                  // this sketch restarts advertising itself
  server.onConnect(onBleConnect);
  server.onDisconnect(onBleDisconnect);

  BLEService svc = server.createService(BLEUUID(NUS_SERVICE));
  txChar = svc.createCharacteristic(BLEUUID(NUS_TX), BLEProperty::Notify, BLEPermission::None);
  BLECharacteristic rx = svc.createCharacteristic(
      BLEUUID(NUS_RX), BLEProperty::Write | BLEProperty::WriteNR, BLEPermission::WriteOpen);
  rx.onWrite(onBleWrite);
  server.start();

  BLEAdvertising adv = BLE.getAdvertising();
  adv.addServiceUUID(BLEUUID(NUS_SERVICE));
  adv.setScanResponse(true);
  Serial.printf("Bluetooth name: %s\n", name);
  openSetupWindow();
}

void updateSetupWindow(unsigned long now) {
  // Wi-Fi down for a while -> keep Bluetooth available so it can be fixed
  if (WiFi.status() == WL_CONNECTED) wifiDownSince = 0;
  else if (wifiDownSince == 0) wifiDownSince = now;
  if (wifiDownSince && now - wifiDownSince >= WIFI_DOWN_OPEN_MS && !advertising && !bleConnected) openSetupWindow();

  // Close the window when it has expired and nobody is connected
  if (advertising && !bleConnected && (long)(now - windowEnd) > 0 &&
      !(wifiDownSince && now - wifiDownSince >= WIFI_DOWN_OPEN_MS)) {
    BLE.stopAdvertising();
    advertising = false;
    Serial.println("Bluetooth setup window closed (hold the button 3 s to reopen)");
  }
}

// Wi-Fi 
void startWifi() {
  WiFi.mode(WIFI_STA);
  if (cfgSsid.length() == 0) { Serial.println("No Wi-Fi saved yet. Use Bluetooth or USB setup."); return; }
  WiFi.begin(cfgSsid.c_str(), cfgPass.c_str());          // non-blocking
  Serial.printf("Connecting to Wi-Fi \"%s\" ...\n", cfgSsid.c_str());
}

// Commands (same text commands over USB and Bluetooth)
void handleCommand(String line, bool fromBle) {
  line.trim();
  if (line.length() == 0) return;
  String cmd = line, val = "";
  int eq = line.indexOf('=');
  if (eq >= 0) { cmd = line.substring(0, eq); val = line.substring(eq + 1); }
  cmd.trim(); cmd.toUpperCase();

  if (cmd == "AUTH") {
    if (!fromBle) { reply("OK"); return; }
    if (pinLocked && (long)(millis() - pinLockUntil) < 0) { reply("ERR too many wrong PINs, wait 1 minute"); return; }
    pinLocked = false;
    if (val == String(SETUP_PIN)) { bleAuthed = true; pinFails = 0; reply("OK authorised"); }
    else {
      if (++pinFails >= 5) { pinFails = 0; pinLocked = true; pinLockUntil = millis() + 60000UL; }
      reply("ERR wrong PIN");
    }
    return;
  }
  if (fromBle && !bleAuthed && cmd != "HELP") { reply("ERR send AUTH=<pin> first"); return; }

  if (cmd == "HELP") {
    reply("INFO AUTH=pin (Bluetooth only) | STATUS | SCAN");
    reply("INFO SSID=name | PASS=password | SERVER=ip-or-url | KEY=product-key | APPLY");
    reply("INFO FORGET (erase Wi-Fi) | REBOOT");
    reply("OK");
  } else if (cmd == "STATUS") {
    reply("S device=" + String(DEVICE_ID));
    reply("S wifi=" + String(WiFi.status() == WL_CONNECTED ? 1 : 0));
    reply("S ssid=" + cfgSsid);
    reply("S ip=" + (WiFi.status() == WL_CONNECTED ? WiFi.localIP().toString() : String("")));
    reply("S rssi=" + String(WiFi.status() == WL_CONNECTED ? WiFi.RSSI() : 0));
    reply("S server=" + cfgServer);
    reply("S key=" + maskKey(cfgKey));
    reply("S keystate=" + String(cfgKey.length() == 0 ? "missing" : keyState == 1 ? "accepted" : keyState == 2 ? "rejected" : "unknown"));
    reply("S temp=" + (tempValid ? String(temperature, 1) : String("")));
    reply("S door=" + String(doorOpen ? "open" : "closed"));
    reply("OK");
  } else if (cmd == "SCAN") {
    lastScanAt = millis();
    int n = WiFi.scanNetworks(false, false);
    if (n < 0) { reply("ERR scan failed, try again"); return; }
    int shown = 0;
    for (int i = 0; i < n && shown < 12; i++) {
      String s = WiFi.SSID(i);
      if (s.length() == 0) continue;
      s.replace('\n', ' '); s.replace('\r', ' ');
      reply("NET " + String(WiFi.RSSI(i)) + " " + s);
      shown++;
    }
    WiFi.scanDelete();
    lastScanAt = millis();
    reply("SCANDONE");
  } else if (cmd == "SSID") {
    if (val.length() == 0 || val.length() > 32) { reply("ERR SSID must be 1 to 32 characters"); return; }
    stSsid = val; stSsidSet = true; reply("OK");
  } else if (cmd == "PASS") {
    if (val.length() > 63) { reply("ERR password too long"); return; }
    stPass = val; stPassSet = true; reply("OK");
  } else if (cmd == "SERVER") {
    String url = buildServerUrl(val);
    if (url.length() == 0) { reply("ERR empty server"); return; }
    stServer = url; stServerSet = true; reply("OK " + url);
  } else if (cmd == "KEY") {
    String k = normalizeKey(val);
    if (!keyLooksValid(k)) { reply("ERR product key must be 8-40 characters: A-Z, 0-9 and -"); return; }
    stKey = k; stKeySet = true; reply("OK key " + maskKey(k));
  } else if (cmd == "APPLY") {
    if (!stSsidSet && !stPassSet && !stServerSet && !stKeySet) { reply("ERR nothing to apply"); return; }
    if (stServerSet || stKeySet) sendFails = 0;           // new settings: try again straight away
    if (stServerSet) {
      cfgServer = stServer;
      prefs.putString("server", cfgServer);
      sendNow = true;
    }
    if (stKeySet) {
      cfgKey = stKey;
      prefs.putString("key", cfgKey);
      keyState = 0;
      sendNow = true;
    }
    if (stPassSet && !stSsidSet) { stSsid = cfgSsid; stSsidSet = true; }   // password change only
    bool wifiChanged = stSsidSet;
    if (stSsidSet) {
      cfgSsid = stSsid;
      cfgPass = stPassSet ? stPass : String("");
      prefs.putString("ssid", cfgSsid);
      prefs.putString("pass", cfgPass);
      WiFi.disconnect();
      delay(100);
      WiFi.begin(cfgSsid.c_str(), cfgPass.c_str());
      applyPending = true;
      applyAt = millis();
    }
    stSsid = stPass = stServer = stKey = "";
    stSsidSet = stPassSet = stServerSet = stKeySet = false;
    reply(wifiChanged ? "OK saved, connecting to Wi-Fi..." : "OK saved");
  } else if (cmd == "FORGET") {
    prefs.remove("ssid"); prefs.remove("pass");
    cfgSsid = ""; cfgPass = "";
    WiFi.disconnect(true);
    reply("OK Wi-Fi erased");
  } else if (cmd == "REBOOT") {
    reply("OK rebooting");
    delay(300);
    ESP.restart();
  } else {
    reply("ERR unknown command, send HELP");
  }
}

void pollCommands() {
  // USB serial
  static String serBuf;
  while (Serial.available()) {
    char c = Serial.read();
    if (c == '\n' || c == '\r') {
      if (serBuf.length()) { handleCommand(serBuf, false); serBuf = ""; }
    } else if (serBuf.length() < 200) {
      serBuf += c;
    }
  }
  // Bluetooth queue
  while (qHead != qTail) {
    String l = bleQueue[qHead];
    qHead = (qHead + 1) % 8;
    handleCommand(l, true);
  }
}

// Sensors and sending
void readTemperature() {
  // Read the conversion started 5 s ago, then start the next one. This avoids ~750 ms of
  // blocking per reading (the door switch, buttons and buzzer stay responsive).
  float t = sensors.getTempCByIndex(0);
  sensors.requestTemperatures();
  // 85.0 C is the DS18B20 power-on value (conversion not finished or weak power), not a real reading
  tempValid = (t != DEVICE_DISCONNECTED_C && t > -55.0 && t < 125.0 && fabsf(t - 85.0f) > 0.01f);
  if (!tempValid) { Serial.println("Temperature sensor error"); return; }
  temperature = t;
  Serial.printf("Temperature: %.2f C\n", temperature);
  if (temperature > TEMP_LIMIT_C) {
    if (!tempHigh) { tempHigh = true; tempHighSince = millis(); }
  } else {
    tempHigh = false;
  }
}

void updateDoor() {
  bool raw = readRawOpen();
  unsigned long now = millis();
  if (raw != rawOpenLast) { rawOpenLast = raw; rawChangedAt = now; }
  if (raw != doorOpen && now - rawChangedAt >= 50) {
    doorOpen = raw;
    doorOpenSince = now;
    sendNow = true;
    Serial.println(doorOpen ? "Door OPEN" : "Door CLOSED");
  }
}

void sendReading() {
  if (WiFi.status() != WL_CONNECTED) { Serial.println("No Wi-Fi, reading not sent"); return; }
  if (cfgServer.length() == 0)       { Serial.println("No server set, reading not sent"); return; }
  if (cfgKey.length() == 0)          { Serial.println("No product key set (send KEY=... over USB/Bluetooth), reading not sent"); return; }
  if (sendFails > 0 && (long)(millis() - nextSendAt) < 0) return;   // still backing off
  String body = "{\"productKey\":\"" + cfgKey + "\",\"deviceId\":\"" + String(DEVICE_ID) + "\",";
  if (tempValid) body += "\"temperature\":" + String(temperature, 2) + ",";
  body += "\"doorOpen\":" + String(doorOpen ? "true" : "false") + "}";

  HTTPClient http;
  http.setConnectTimeout(2000);     // default is 5 s, which freezes the alarms when the server is down
  http.setTimeout(3000);
  if (http.begin(cfgServer)) {
    http.addHeader("Content-Type", "application/json");
    int code = http.POST(body);
    Serial.printf("POST temp=%s door=%s key=%s -> %d\n",
                  tempValid ? String(temperature, 2).c_str() : "error",
                  doorOpen ? "open" : "closed", maskKey(cfgKey).c_str(), code);
    if (code <= 0) {                // could not reach the server: 5 s, 10 s, 20 s ... up to 60 s between tries
      if (sendFails < 5) sendFails++;
      nextSendAt = millis() + min(60000UL, 5000UL << (sendFails - 1));
    } else {
      sendFails = 0;
    }
    if (code == 201) {
      keyState = 1;
    } else if (code == 401 || code == 403) {
      if (keyState != 2) Serial.println("Server REJECTED the product key (unknown, or not linked to an account yet).");
      keyState = 2;
    }
    http.end();
  }
}

void setup() {
  Serial.begin(115200);
  pinMode(PIN_REED, INPUT);
  pinMode(PIN_MUTE, INPUT_PULLUP);
  pinMode(PIN_BUZZER, OUTPUT);
  digitalWrite(PIN_BUZZER, LOW);
  setLed(false, false, false);
  sensors.begin();
  sensors.setWaitForConversion(false);          // non-blocking reads, see readTemperature()
  sensors.requestTemperatures();

  prefs.begin("fridge", false);
  cfgSsid   = prefs.getString("ssid",   DEFAULT_SSID);
  cfgPass   = prefs.getString("pass",   DEFAULT_PASS);
  cfgServer = buildServerUrl(prefs.getString("server", DEFAULT_SERVER));
  cfgKey    = normalizeKey(prefs.getString("key", DEFAULT_PRODUCT_KEY));
  if (!keyLooksValid(cfgKey)) cfgKey = "";

  doorOpen = readRawOpen();
  rawOpenLast = doorOpen;
  doorOpenSince = millis();

  if (String(SETUP_PIN) == "1234") Serial.println("WARNING: SETUP_PIN is still the default 1234. Change it.");
  startWifi();
  setupBle();
  delay(800);                                   // let the first conversion finish
  readTemperature();
  sendNow = true;
}

void loop() {
  unsigned long now = millis();

  updateDoor();
  pollCommands();
  updateSetupWindow(now);

  // Hold the mute button 3 s -> open the Bluetooth setup window
  static unsigned long muteDownAt = 0;
  static bool longDone = false;
  if (digitalRead(PIN_MUTE) == LOW) {
    if (muteDownAt == 0) { muteDownAt = now; longDone = false; }
    if (!longDone && now - muteDownAt >= LONG_PRESS_MS) { longDone = true; openSetupWindow(); }
  } else {
    // short press (released before the 3 s long press) toggles mute; 30 ms filters switch bounce
    if (muteDownAt != 0 && !longDone && now - muteDownAt >= 30) muted = !muted;
    muteDownAt = 0;
  }

  // Report the result of a Wi-Fi change
  if (applyPending) {
    if (WiFi.status() == WL_CONNECTED) {
      applyPending = false;
      reply("WIFI OK ip=" + WiFi.localIP().toString() + " rssi=" + String(WiFi.RSSI()));
    } else if (now - applyAt > 20000UL) {
      applyPending = false;
      reply("WIFI FAIL wrong password, 5 GHz network, or out of range");
    }
  }

  // Reconnect Wi-Fi if it dropped (not right after a scan or an apply)
  if (WiFi.status() != WL_CONNECTED && cfgSsid.length() && !applyPending &&
      now - lastWifiTry >= 10000 && now - lastScanAt >= 15000) {
    lastWifiTry = now;
    WiFi.disconnect();
    WiFi.begin(cfgSsid.c_str(), cfgPass.c_str());
  }

  // Read and send
  bool timeUp = (now - lastSend >= SEND_EVERY_MS);
  if (timeUp || sendNow) {
    if (timeUp) readTemperature();
    sendReading();
    lastSend = millis();
    sendNow = false;
  }

  // Alarms
  now = millis();
  bool tempAlarm = tempHigh && (now - tempHighSince >= TEMP_ALARM_AFTER_MS);
  bool doorAlarm = doorOpen && (now - doorOpenSince >= DOOR_ALARM_AFTER_MS);
  bool alarm = tempAlarm || doorAlarm;

  if (!alarm) muted = false;                       // mute resets when the alarm ends

  bool beep = alarm && !muted && ((now / 500) % 2 == 0);
  driveBuzzer(beep);

  // LED: red = temperature, yellow = door, magenta = setup client connected,
  //      blue = no Wi-Fi / probe error / product key missing or rejected, green = OK
  if (tempAlarm)                                        setLed(true, false, false);
  else if (doorAlarm)                                   setLed(true, true, false);
  else if (bleConnected)                                setLed(true, false, true);
  else if (WiFi.status() != WL_CONNECTED || !tempValid || cfgKey.length() == 0 || keyState == 2) setLed(false, false, true);
  else                                                  setLed(false, true, false);
}

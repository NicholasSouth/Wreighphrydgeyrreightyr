# Wreighphrydgeyrreightyr: Smart Refrigerator Monitor

A low-cost IoT system that watches a refrigerator and tells you when something is wrong.

An **ESP32** reads the fridge temperature (DS18B20 probe) and door state (reed switch), sounds a local buzzer and RGB LED alarm, and sends a reading every 5 seconds over Wi-Fi to a **Java servlet backend** (Tomcat 9 + SQL Server). The **website** shows a live dashboard, temperature chart, alerts, food inventory with expiry tracking, and barcode scanning.

## Features

- Live temperature and door status, with alerts when the temperature stays above 8 °C or the door stays open for more than 60 s
- Local alarm: buzzer plus RGB LED (green normal, red temperature, yellow door, blue Wi-Fi/probe/key problem, magenta setup connection)
- Food inventory with expiry status and barcode scanning (Scan IN / Scan OUT) from a phone camera
- User accounts with email verification, one product key per fridge, and multiple fridges per account
- Wi-Fi, server and product key set over USB or Bluetooth, so the firmware never needs re-uploading when the network changes

## Technology stack

| Layer | Technology |
| --- | --- |
| Hardware | ESP32, DS18B20 probe, reed switch, RGB LED, buzzer, push button |
| Firmware | Arduino C++ (OneWire, DallasTemperature, Preferences, BLE) |
| Communication | Wi-Fi with HTTP POST (JSON); Bluetooth LE for setup only |
| Backend | Java servlets, Apache Tomcat 9, Gson, JavaMail |
| Database | SQL Server, JDBC |
| Frontend | HTML, CSS, JavaScript, Chart.js, html5-qrcode |

## Requirements

**Computer (server)**
- Windows PC or laptop (the guide assumes Windows)
- SQL Server and SQL Server Management Studio (SSMS)
- Eclipse IDE for Enterprise Java and Web Developers
- Apache Tomcat 9
- Java 11 or newer (the JDBC, Gson and JavaMail libraries are already bundled in `WEB-INF/lib`)

**Hardware**
- ESP32 NodeMCU (38 pins, USB-C), DS18B20 waterproof probe, 4.7 kΩ resistor, reed switch module and magnet, common-anode RGB LED with three 220 Ω resistors, 5 V buzzer, push button, breadboard and jumper wires, USB-C data cable, 5 V charger

**Firmware tools**
- Arduino IDE with the Arduino-ESP32 core **4.x** (the sketch uses `#include <BLE.h>`)
- Libraries: **OneWire** and **DallasTemperature** (install from the Library Manager)

## Part 1: Install the database and the website

### 1. Create the database

1. In **SQL Server Configuration Manager**, enable **TCP/IP** on port **1433**, then restart the SQL Server service.
2. In SSMS, make sure the server allows **SQL Server and Windows Authentication mode** (right-click the server > Properties > Security), and restart the service if you changed it.
3. Open `script.sql` in SSMS and change the password in the `CREATE LOGIN` line (`CHANGE_THIS_PASSWORD`) to your own.
4. Run the script once. It creates the database `Wreighphrydgeyrreightyr` in your server's default data folder, a SQL login and user with the same name (`db_owner` on that database), and the six tables (`users`, `devices`, `products`, `inventory_batches`, `sensor_readings`, `alerts`). It has no hard-coded file paths and no SQL Server version setting.
5. Use that login name and the password you chose for `DB_USER` and `DB_PASS` in `Config.java` (see step 3 below).

### Create a product key for your fridge

The website only *links* an existing key to an account; it never creates one. Add a key for each fridge in SSMS (the format is `FR-XXXX-XXXX-XXXX-XXXX`, up to 40 characters, and each must be unique):

```sql
USE [Wreighphrydgeyrreightyr];
INSERT INTO devices (product_key) VALUES (N'FR-A1B2-C3D4-E5F6-0789');
```

Use this key in **My fridges** on the website and as `KEY=` in the firmware setup.

### 2. Import the web project

1. Import the web project into Eclipse as a dynamic web project. The source is split into `java/` (packages `model`, `service`, `servlet`, `util`) and `webapp/` (JSP pages, scripts, styles).
2. The required libraries are already bundled in `webapp/WEB-INF/lib`: Microsoft JDBC Driver for SQL Server (`mssql-jdbc-13.4.0.jre11`), Gson, JavaMail (`javax.mail`) and `activation`. Make sure they are on the project's build path (Eclipse normally picks up `WEB-INF/lib` automatically).
3. Use **Java 11 or newer**, since the bundled JDBC driver is the `jre11` build.
4. Chart.js and html5-qrcode are also bundled in `webapp/scripts/lib`, so the website works without internet access.

### 3. Change the placeholders in `Config.java.example`

The repository ships `Config.java.example` (package `util`) with placeholder values so that no real passwords are committed. Replace the placeholders with your own settings:

| Constant | Placeholder | Replace with |
| --- | --- | --- |
| `DB_USER` | `YOUR_USERNAME` | The SQL login from the database step (`Wreighphrydgeyrreightyr`) |
| `DB_PASS` | `YOUR_PASSWORD` | The password you chose for that login |
| `SMTP_USER` | `YOUR_EMAIL` | The email account that sends the verification codes |
| `SMTP_PASS` | `YOUR_EMAIL_APP_PASSWORD` | An app password for that account (a normal account password usually will not work with Gmail) |

The other values have working defaults. Change them only if your setup differs:

- `DB_URL`: defaults to `jdbc:sqlserver://localhost:1433;databaseName=Wreighphrydgeyrreightyr`. Edit it if SQL Server is on another host or port.
- `SMTP_HOST` / `SMTP_PORT`: default to `smtp.gmail.com` and `587`.
- `MAIL_FROM`: defaults to `SMTP_USER`.

Steps:

1. Open `Config.java.example` and replace each placeholder above with your own value. Replace only the second string in each `prop(...)` line, for example `prop("fridge.db.user", "sa")`.
2. Save the file as **`Config.java`** in the `util` package (remove the `.example` suffix, or copy it) so the project compiles it. Do not commit your real `Config.java`.

Notes:

- **Email is optional for testing.** Set `SMTP_PASS` to `CHANGE_ME` and the verification code is printed in the **Tomcat/Eclipse console** instead of being emailed, which is enough to create an account.
- Each setting can also be overridden with a Java system property (for example `-Dfridge.db.user=...` in the Tomcat launch configuration), so you do not have to edit the file.
- The same file holds the account rules (a code works for 15 minutes with 5 attempts, 5 wrong passwords lock an account for 10 minutes) and the alert rules: 8 °C limit, 60 s alarm delays, 3 days for "expiring soon", 20 s before a fridge counts as offline, and 30 days of kept readings. If you change the temperature limit or delays, change them in the firmware too so the LED and buzzer match the website.

### 4. Run the website

1. In Eclipse, add **Tomcat 9** as a server and run the project on it.
2. Open `http://localhost:8080/Wreighphrydgeyrreightyr/` and **create an account** (email, a password of at least 8 characters, and optionally the product key printed with the fridge). Enter the six-digit code from your email or the Tomcat console.
3. When Windows asks, **allow Tomcat through the firewall for private networks**, so the ESP32 and phones can connect.
4. Open **My fridges** and link the fridge's **product key**. A key must be linked before the website accepts readings from it.

## Part 2: Build and install the ESP32 firmware

### 1. Wire the hardware

| Part | Part pin or wire | ESP32 pin |
| --- | --- | --- |
| DS18B20 probe | Red (power) | 3V3 |
| DS18B20 probe | Black (ground) | GND |
| DS18B20 probe | Yellow (data), plus 4.7 kΩ resistor to 3V3 | G4 |
| Reed switch module | VCC / GND / DO | 3V3 / GND / G27 |
| RGB LED (common anode) | Longest leg | 5V |
| RGB LED | Red, green, blue legs, each through 220 Ω | G26, G32, G33 |
| Buzzer | + pin / other pin | G25 / GND |
| Push button | One wire / other wire | G14 / GND |

Only the probe cable goes inside the fridge. Keep the ESP32 and breadboard dry outside it, and place the magnet within about 1 cm of the reed module when the door is closed.

### 2. Configure the Arduino IDE

1. Select **Tools > Board > ESP32 Dev Module**.
2. Select **Tools > Partition Scheme > "Huge APP (3MB No OTA/1MB SPIFFS)"**. Wi-Fi and Bluetooth together do not fit the default partition.
3. In the Library Manager, install **OneWire** and **DallasTemperature**.

### 3. Change the setup PIN and upload

1. At the top of `SmartFridge_Firmware.ino`, change `SETUP_PIN` from its default (`"1234"`). This PIN is required for Bluetooth setup.
2. Leave `DEFAULT_SSID`, `DEFAULT_PASS`, `DEFAULT_SERVER` and `DEFAULT_PRODUCT_KEY` empty. You will save them over USB or Bluetooth in the next step.
3. Upload the sketch over the USB-C cable.

### 4. Connect the ESP32 to the server

1. On the laptop running Tomcat, run `ipconfig` in Command Prompt and note the **IPv4 address**. The laptop and ESP32 must be on the same **2.4 GHz** network.
2. Open the Arduino **Serial Monitor** at **115200** baud and send these commands one line at a time:

   ```
   SSID=<your Wi-Fi name>
   PASS=<your Wi-Fi password>
   SERVER=<laptop IPv4 address>
   KEY=<product key>
   APPLY
   ```

3. The same commands work over Bluetooth after `AUTH=<your PIN>`. You can use the Wi-Fi setup page: <https://nicholassouth.github.io/wifi-setup/> (opened with the Wi-Fi setup button in the website header).
4. Check that the Serial Monitor shows a POST answered with **201** and that the dashboard shows the live temperature within about 5 seconds.

If the laptop's IP address changes later (for example on a hotspot), send `SERVER=<new IP>` and `APPLY`, or enter it on the Wi-Fi setup page. The firmware does not need to be uploaded again.

### Setup commands

| Command | Purpose |
| --- | --- |
| `AUTH=pin` | Unlock setup over Bluetooth (not needed over USB) |
| `STATUS` | Show Wi-Fi, server, masked key, temperature and door |
| `SCAN` | List nearby Wi-Fi networks |
| `SSID=name`, `PASS=password` | Stage the Wi-Fi name and password |
| `SERVER=address` | Stage the server (an IP address or a full URL) |
| `KEY=product-key` | Stage this fridge's product key |
| `APPLY` | Save the staged values and reconnect |
| `FORGET` | Erase the saved Wi-Fi |
| `REBOOT` | Restart the ESP32 |

Holding the push button for 3 seconds opens the 5-minute Bluetooth setup window. A short press mutes or unmutes the buzzer.

## Troubleshooting

| Symptom | Likely cause |
| --- | --- |
| LED is **blue** | No Wi-Fi, a probe error, or a missing or rejected product key. Run `STATUS` in the Serial Monitor. |
| Server answers **401** | Unknown product key. Check the key typed with `KEY=`. |
| Server answers **403** | The key exists but is not linked to an account yet. Link it in **My fridges**. |
| Server answers **400** | Malformed reading. Check the firmware matches the backend version. |
| Temperature shows a probe error | The probe reads -127 °C (no probe found). Check the 4.7 kΩ resistor between data and 3V3. |
| ESP32 cannot reach the server | Check the laptop IP, that both are on the same 2.4 GHz network, and that Tomcat is allowed through the firewall. |
| No verification email | Set `SMTP_PASS` to `CHANGE_ME` to read the code in the Tomcat console, or check the SMTP settings and use an app password. |
| Sketch is too large to upload | Set the partition scheme to "Huge APP (3MB No OTA/1MB SPIFFS)". |

## API overview

| Path | Methods | Purpose |
| --- | --- | --- |
| `/api/readings` | POST, GET | ESP32 sends a reading (checked by product key); website lists recent readings |
| `/api/status` | GET | Current temperature, door and state of one fridge |
| `/api/history` | GET | Temperature history for the chart |
| `/api/summary` | GET | Totals for the dashboard tiles |
| `/api/inventory` | GET, POST, PUT, DELETE | Manage food batches |
| `/api/products` | GET, POST | Look up a barcode; register a new product |
| `/api/scan-out` | POST | Remove food by barcode |
| `/api/alerts` | GET, POST | List alerts; mark as read |
| `/api/devices` | GET, POST, DELETE | List, link and remove fridges |
| `/api/auth/...` | GET, POST | Register, verify email, log in, reset and change password |

You can test a reading without the ESP32 using a single `curl` POST to `/api/readings` with the JSON body `{"productKey", "deviceId", "temperature", "doorOpen"}`.

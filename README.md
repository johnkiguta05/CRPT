# Alpha Alert & Hedge Monitor (Desktop)

A Java/JavaFX desktop application that scans Binance market data across
multiple timeframes, computes momentum indicators (RSI, MACD, Bollinger
Bands, volume spikes, candlestick patterns, Stochastic, ATR), layers in
CoinGecko trending/sentiment data, and surfaces colour-coded alerts with
hedge strategy advice and desktop notifications.

This tool is **read-only** — it never requires API keys, never logs into
your exchange account, and never places trades. It only calls public,
unauthenticated endpoints.

## Requirements

- **Java 17 or newer** (JDK, not just JRE) — [Adoptium Temurin](https://adoptium.net/) is a good free source
- **Maven 3.8+** — [Download Maven](https://maven.apache.org/download.cgi)
- An internet connection (the app calls Binance and CoinGecko's public APIs at runtime)

Check your versions:
```bash
java -version
mvn -version
```

## Project structure

```
crypto-alpha-monitor/
├── pom.xml
└── src/main/
    ├── java/com/alphamonitor/
    │   ├── MainApp.java                 # JavaFX entry point
    │   ├── model/                       # Data classes (CoinData, HedgeAdvice, UserSettings)
    │   ├── service/                     # Binance/CoinGecko clients, indicators, scorer, scanner, notifications
    │   └── ui/                          # MainController + AlertCardFactory (JavaFX UI)
    └── resources/css/theme.css          # Colourful dark theme
```

## Running it (development mode)

From the `crypto-alpha-monitor` directory:

```bash
mvn clean javafx:run
```

This compiles the project and launches the JavaFX window directly.

## Building a runnable JAR

```bash
mvn clean package
```

This produces a "fat jar" (with all dependencies bundled) at:

```
target/crypto-alpha-monitor-1.0.0.jar
```

Run it with:

```bash
java -jar target/crypto-alpha-monitor-1.0.0.jar
```

## Building a native installer (Windows .exe / macOS .dmg / Linux .deb)

Once you have the fat jar, use `jpackage` (bundled with JDK 17+):

### Windows
```bash
jpackage --input target/ --name "AlphaAlertMonitor" --main-jar crypto-alpha-monitor-1.0.0.jar --main-class com.alphamonitor.MainApp --type exe --win-shortcut --win-menu
```

### macOS
```bash
jpackage --input target/ --name "AlphaAlertMonitor" --main-jar crypto-alpha-monitor-1.0.0.jar --main-class com.alphamonitor.MainApp --type dmg
```

### Linux
```bash
jpackage --input target/ --name "AlphaAlertMonitor" --main-jar crypto-alpha-monitor-1.0.0.jar --main-class com.alphamonitor.MainApp --type deb
```

This produces a double-clickable installer that places the app in your
Start Menu / Applications folder like any other desktop program — no Java
installation required for end users (jpackage bundles a minimal runtime).

## Using the app

1. **Timeframes** — toggle which candle intervals (1m–4h) to scan.
2. **Scan Now** — runs a full scan across all 24 tracked coins and your
   selected timeframes. Progress is shown in the bar below the controls.
3. **Auto-scan** — toggle on and pick an interval (1/5/10/15 min) to have
   the app re-scan automatically and raise new alerts as conditions change.
4. **Alert Feed** — each card shows the signal type, score, RSI, MACD,
   volume spike, Stochastic, candlestick patterns, and a "Trending" badge
   if the coin is currently trending on CoinGecko.
   - **Trade Plan** and **Why Moving?** open a dialog with a ready-made
     prompt you can paste into Claude or another AI assistant for a
     deeper analysis or live news search.
   - **Hedge Advice** expands an in-place panel with entry, stop loss,
     two targets, position size, hedge size, and a hedge instrument
     recommendation — all scaled to your portfolio size and risk settings.
5. **Watchlist** — all scanned coins ranked by their best momentum score,
   with a timeframe-confluence bar.
6. **Multi-TF** — see each coin's score across every active timeframe at
   a glance, to spot confluence (multiple timeframes agreeing).
7. **News & Trending** — global Fear & Greed index, market cap change,
   BTC dominance, and CoinGecko's current trending searches.
8. **Settings** — configure alert thresholds, portfolio size, risk per
   trade, hedge ratio, sound, and desktop notifications.

## Important disclaimer

All scores, signals, and hedge suggestions are **calculated estimates**
based on technical indicators and search-trend popularity — they are
**not financial advice and not guarantees**. Cryptocurrency trading
carries a substantial risk of loss. Always do your own research and
never risk money you cannot afford to lose.

## Customizing the coin list

Edit `MarketScanner.DEFAULT_PAIRS` in
`src/main/java/com/alphamonitor/service/MarketScanner.java` to track
different Binance USDT pairs.

## Troubleshooting

- **"Module javafx.controls not found"** — make sure you're using the
  `javafx-maven-plugin` (`mvn javafx:run`), which sets up the module path
  automatically. Running the fat jar with plain `java -jar` also works
  because JavaFX is bundled by the shade plugin.
- **No system tray icon / no desktop notifications** — some Linux desktop
  environments don't support `java.awt.SystemTray`. The app will still run;
  notifications will simply be skipped (sound alerts still work).
- **Scan fails immediately** — check your internet connection. The app
  calls `api.binance.com` and `api.coingecko.com` directly; corporate
  firewalls or VPNs sometimes block these.

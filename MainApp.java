package com.alphamonitor;

import com.alphamonitor.ui.MainController;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;

/**
 * Entry point for the Alpha Alert & Hedge Monitor desktop application.
 *
 * This is a JavaFX desktop app that scans Binance market data for momentum
 * signals across multiple timeframes, layers in CoinGecko trending/sentiment
 * data, and surfaces alerts with hedge advice in a colourful dashboard.
 *
 * Run with:  mvn javafx:run
 * Package with: mvn clean package   (produces a runnable fat jar via shade plugin)
 * Native installer: jpackage (see README.md)
 */
public class MainApp extends Application {

    @Override
    public void start(Stage primaryStage) {
        BorderPane root = new BorderPane();
        MainController controller = new MainController(primaryStage);
        root.setCenter(controller.getView());
        root.getStyleClass().add("bg-root");

        Scene scene = new Scene(root, 1180, 760);
        scene.getStylesheets().add(getClass().getResource("/css/theme.css").toExternalForm());

        primaryStage.setTitle("Alpha Alert & Hedge Monitor");
        primaryStage.setScene(scene);
        primaryStage.setMinWidth(900);
        primaryStage.setMinHeight(600);
        primaryStage.show();

        // Ensure background scanning threads are stopped on close.
        primaryStage.setOnCloseRequest(e -> controller.shutdown());
    }

    public static void main(String[] args) {
        launch(args);
    }
}

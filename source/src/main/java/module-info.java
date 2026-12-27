module um.catchup.catchup {
    requires javafx.controls;
    requires javafx.fxml;


    opens um.catchup.catchup to javafx.fxml;
    exports um.catchup.catchup;
}
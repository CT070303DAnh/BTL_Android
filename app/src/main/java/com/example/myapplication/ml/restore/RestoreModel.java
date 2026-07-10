package com.example.myapplication.ml.restore;

public enum RestoreModel {
    OPENCV("opencv", "OpenCV"),
    GFPGAN("gfpgan", "GFPGAN");

    public final String apiValue;
    public final String displayName;

    RestoreModel(String apiValue, String displayName) {
        this.apiValue = apiValue;
        this.displayName = displayName;
    }
}

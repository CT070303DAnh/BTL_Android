package com.example.myapplication.ml.restore;

public enum RestoreType {
    BASIC_RESTORE("Phuc hoi anh cu", "restore.tflite");

    public final String displayName;
    public final String modelAssetName;

    RestoreType(String displayName, String modelAssetName) {
        this.displayName = displayName;
        this.modelAssetName = modelAssetName;
    }
}

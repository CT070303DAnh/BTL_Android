package com.example.myapplication.ml.style;

import com.example.myapplication.R;

public enum ArtStyle {
    VAN_GOGH("Van Gogh", R.drawable.style_vangogh),
    SON_MAI("Sơn mài", R.drawable.style_sonmai),
    TNV("TNV", R.drawable.style_tnv),
    SON_DAU("Sơn dầu", R.drawable.style_son_dau),
    TRUNG_QUOC("Trung Quốc", R.drawable.style_tq),
    NHAT_BAN("Nhật Bản", R.drawable.style_nhatban),
    NHAT_BAN_1("Nhật Bản 1", R.drawable.style_nhatban1);


    public final String displayName;
    public final int previewDrawableId;

    ArtStyle(String displayName, int previewDrawableId) {
        this.displayName = displayName;
        this.previewDrawableId = previewDrawableId;
    }
}

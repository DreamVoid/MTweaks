package com.android.systemui.plugins.qs;

import android.content.Context;
import android.graphics.drawable.Drawable;

public interface QSTile {
    class State {
        public Icon icon;
        public int state;
        public CharSequence label;
        public CharSequence secondaryLabel;
        public CharSequence contentDescription;
        public CharSequence stateDescription;
        public String expandedAccessibilityClassName;
        public boolean handlesLongClick = true;
        public boolean handlesSecondaryClick = false;
        public String spec;
    }

    class AdapterState extends State {
        public boolean value;
    }

    class BooleanState extends AdapterState {
    }

    abstract class Icon {
        public abstract Drawable getDrawable(Context context);
    }
}

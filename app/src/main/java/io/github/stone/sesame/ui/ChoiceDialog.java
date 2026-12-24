package io.github.stone.sesame.ui;

import android.content.Context;
import androidx.appcompat.app.AlertDialog;
import io.github.stone.sesame.R;
import io.github.stone.sesame.data.modelFieldExt.ChoiceModelField;

public class ChoiceDialog {

    public static void show(Context c, CharSequence title, ChoiceModelField choiceModelField) {
        show(c, title, choiceModelField, null);
    }

    public static void show(Context c, CharSequence title, ChoiceModelField choiceModelField,
                            final Runnable onDismiss) {
        AlertDialog dialog = new AlertDialog.Builder(c)
                .setTitle(title)
                .setSingleChoiceItems(choiceModelField.getExpandKey(), choiceModelField.getValue(),
                        (p1, p2) -> choiceModelField.setObjectValue(p2))
                .setPositiveButton(c.getString(R.string.ok), null)
                .create();
        if (onDismiss != null) {
            dialog.setOnDismissListener(d -> onDismiss.run());
        }
        dialog.show();
    }

}

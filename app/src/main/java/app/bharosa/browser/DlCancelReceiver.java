package app.bharosa.browser;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** "Cancel" button on a video download notification. */
public class DlCancelReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        long id = i.getLongExtra(MediaSaver.EXTRA_ID, -1);
        if (id >= 0) MediaSaver.cancel(id);
    }
}

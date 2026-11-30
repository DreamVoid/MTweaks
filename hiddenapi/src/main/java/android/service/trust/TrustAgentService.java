package android.service.trust;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

public class TrustAgentService extends Service {

    public static final int FLAG_GRANT_TRUST_DISMISS_KEYGUARD = 1;

    public final void grantTrust(
            final CharSequence message, final long durationMs, final int flags) {
    }

    public final void revokeTrust() {
    }

    public final void setManagingTrust(boolean managingTrust) {
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

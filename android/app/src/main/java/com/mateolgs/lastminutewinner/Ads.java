package com.mateolgs.lastminutewinner;

import android.app.Activity;

import androidx.annotation.NonNull;

import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.RequestConfiguration;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

/** Ads that the player asks for, in return for a hint or a rewind. There are no others. */
class Ads {
    interface Result {
        void got(boolean reward);
    }

    private final Activity activity;
    private ConsentInformation consent;
    private volatile RewardedAd ad;
    private volatile boolean mayAsk;
    private boolean started, loading;
    private long failed;
    private Runnable whenLoaded;
    private Result waiting;

    Ads(Activity activity) {
        this.activity = activity;
    }

    void start() {
        if (BuildConfig.REWARD_AD.isEmpty() || consent != null) return;
        consent = UserMessagingPlatform.getConsentInformation(activity);
        consent.requestConsentInfoUpdate(activity, new ConsentRequestParameters.Builder().build(), this::next, e -> next());
        if (consent.canRequestAds()) load();
    }

    private void next() {
        mayAsk = consent.getConsentStatus() == ConsentInformation.ConsentStatus.REQUIRED && consent.isConsentFormAvailable();
        if (consent.canRequestAds()) load();
    }

    /** Is there something to watch? Where the law asks for a choice first, the choice comes with the first ad. */
    boolean ready() {
        if (ad == null && failed > 0 && System.currentTimeMillis() - failed > 60_000) activity.runOnUiThread(this::load);
        return ad != null || mayAsk;
    }

    private void load() {
        if (loading || ad != null) return;
        loading = true;
        failed = 0;
        if (!started) {
            started = true;
            MobileAds.setRequestConfiguration(new RequestConfiguration.Builder()
                    .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_PG).build());
            MobileAds.initialize(activity.getApplicationContext(), s -> { });
        }
        RewardedAd.load(activity, BuildConfig.REWARD_AD, new AdRequest.Builder().build(), new RewardedAdLoadCallback() {
            @Override
            public void onAdLoaded(@NonNull RewardedAd a) {
                loading = false;
                ad = a;
                Runnable f = whenLoaded;
                whenLoaded = null;
                if (f != null) f.run();
            }

            @Override
            public void onAdFailedToLoad(@NonNull LoadAdError e) {
                loading = false;
                failed = System.currentTimeMillis();
                whenLoaded = null;
                end(false);
            }
        });
    }

    void show(Result r) {
        waiting = r;
        if (ad != null) {
            play();
            return;
        }
        if (!mayAsk) {
            end(false);
            return;
        }
        UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity, e -> {
            next();
            if (!consent.canRequestAds()) end(false);
            else if (ad != null) play();
            else whenLoaded = this::play;
        });
    }

    private void play() {
        RewardedAd a = ad;
        ad = null;
        boolean[] earned = {false};
        a.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override
            public void onAdDismissedFullScreenContent() {
                end(earned[0]);
                load();
            }

            @Override
            public void onAdFailedToShowFullScreenContent(@NonNull AdError e) {
                end(false);
                load();
            }
        });
        a.show(activity, reward -> earned[0] = true);
    }

    private void end(boolean ok) {
        Result r = waiting;
        waiting = null;
        if (r != null) r.got(ok);
    }

    boolean choices() {
        return consent != null && consent.getPrivacyOptionsRequirementStatus()
                == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED;
    }

    void showChoices() {
        UserMessagingPlatform.showPrivacyOptionsForm(activity, e -> { });
    }
}

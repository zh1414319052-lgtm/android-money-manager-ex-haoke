/*
 * Copyright (C) 2012-2018 The Android Money Manager Ex Project Team
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package com.money.manager.ex;

import static timber.log.Timber.plant;
import timber.log.Timber;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.database.Cursor;
import android.text.TextUtils;
import android.widget.TextView;

import android.app.Application;
import androidx.preference.PreferenceManager;

import com.amplitude.android.Amplitude;
import com.amplitude.android.AmplitudeKt;
import com.amplitude.android.TrackingOptions;
import com.mikepenz.google_material_typeface_library.GoogleMaterial;
import com.mikepenz.iconics.Iconics;
import com.mikepenz.mmex_icon_font_typeface_library.MMXIconFont;
import com.money.manager.ex.common.MoneyParcelConverter;
import com.money.manager.ex.core.HaokeLocaleHelper;
import com.money.manager.ex.core.InfoKeys;
import com.money.manager.ex.core.database.DatabaseManager;
import com.money.manager.ex.core.ioc.DaggerMmxComponent;
import com.money.manager.ex.core.ioc.MmxComponent;
import com.money.manager.ex.core.ioc.MmxModule;
import com.money.manager.ex.database.MmxOpenHelper;
import com.money.manager.ex.database.QueryAccountBills;
import com.money.manager.ex.database.SecureDatabasePasswordManager;
import com.money.manager.ex.log.DebugTree;
import com.money.manager.ex.log.ScreenTree;
import com.money.manager.ex.log.SysLogTree;
import com.money.manager.ex.servicelayer.InfoService;
import com.money.manager.ex.settings.AppSettings;
import com.money.manager.ex.settings.LookAndFeelSettings;
import com.money.manager.ex.settings.PreferenceConstants;
import com.money.manager.ex.view.RobotoView;
import com.shamanland.fonticon.FontIconTypefaceHolder;

import org.parceler.Parcel;
import org.parceler.ParcelClass;
import org.parceler.ParcelClasses;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

import info.javaperformance.money.Money;
import kotlin.Unit;
import timber.log.Timber;

/**
 * Here we define the parcel converter for Money type.
 */
@ParcelClasses(
    @ParcelClass(
        value = Money.class,
        annotation = @Parcel(converter = MoneyParcelConverter.class))
)
public class MmexApplication
    extends Application {

    static private Amplitude mAmplitude;
    private static MmexApplication appInstance;
    private static float mTextSize;
    private static String userName = "";
    private String mPassword = "";

    public static MmexApplication getApp() {
        return appInstance;
    }

    public static synchronized Amplitude getAmplitude()
    {
        return mAmplitude;
    }

    /**
     * Fix #3117: Only initialize Amplitude when the user explicitly opts in.
     * When anonymous usage statistics are disabled (default), never instantiate
     * the SDK or make any network connections.
     */
    public static synchronized Amplitude ensureAmplitudeIfOptedIn(Context context)
    {
        if (context == null) {
            return null;
        }
        Context appCtx = context.getApplicationContext();
        boolean sendUsage = new AppSettings(appCtx).getGeneralSettings().getSendUsage();
        if (!sendUsage) {
            if (mAmplitude != null) {
                mAmplitude.getConfiguration().setOptOut(true);
            }
            return null;
        }
        if (mAmplitude == null) {
            mAmplitude = AmplitudeKt.Amplitude("0bdd30334ebdaf02862f33d75a242718"
                    , appCtx
                    , configuration -> {
                        configuration.setTrackingOptions(new TrackingOptions());
                        configuration.setOptOut(false);
                        return Unit.INSTANCE;
                    }
            );
        } else {
            mAmplitude.getConfiguration().setOptOut(false);
        }
        return mAmplitude;
    }

    public static synchronized void setAmplitudeOptIn(Context context, boolean optIn)
    {
        if (optIn) {
            ensureAmplitudeIfOptedIn(context);
        } else if (mAmplitude != null) {
            mAmplitude.getConfiguration().setOptOut(true);
        }
    }

    public String getPassword() {
        if (!TextUtils.isEmpty(this.mPassword)) {
            return this.mPassword;
        }
        try {
            String dbPath = new AppSettings(this).getDatabaseSettings().getDatabasePath();
            if (!TextUtils.isEmpty(dbPath)) {
                String savedPassword = SecureDatabasePasswordManager.getInstance(this).getPassword(dbPath);
                if (!TextUtils.isEmpty(savedPassword)) {
                    this.mPassword = savedPassword;
                    return savedPassword;
                }
            }
        } catch (Exception e) {
            Timber.e(e, "Error loading saved database password");
        }
        return "";
    }

    public void setPassword(String password) {
        this.mPassword = password;
        try {
            String dbPath = new AppSettings(this).getDatabaseSettings().getDatabasePath();
            if (!TextUtils.isEmpty(dbPath)) {
                SecureDatabasePasswordManager.getInstance(this).savePassword(dbPath, password);
            }
        } catch (Exception e) {
            Timber.e(e, "Error saving database password");
        }
    }

    public void setPassword(String dbPath, String password) {
        this.mPassword = password;
        try {
            if (!TextUtils.isEmpty(dbPath)) {
                SecureDatabasePasswordManager.getInstance(this).savePassword(dbPath, password);
            }
        } catch (Exception e) {
            Timber.e(e, "Error saving database password for path: %s", dbPath);
        }
    }
    public static float getTextSize() {
        return MmexApplication.mTextSize;
    }

    public static void setTextSize(float textSize) {
        MmexApplication.mTextSize = textSize;
    }

    /**
     * close process application
     */
    public static void killApplication() {
        // close application
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    // Instance fields.

    public MmxComponent iocComponent;
    public AtomicReference<MmxOpenHelper> openHelperAtomicReference;

    // Overrides.

    @Override
    public void onCreate() {
        super.onCreate();

        // update instance of application
        appInstance = this;

        // set default text size.
        setTextSize(new TextView(getApplicationContext()).getTextSize());

        // Font
        SharedPreferences appPreferences = PreferenceManager.getDefaultSharedPreferences(this);
        RobotoView.setUserFont(Integer.parseInt(
            appPreferences.getString(getString(PreferenceConstants.PREF_APPLICATION_FONT), "-1")));
        RobotoView.setUserFontSize(getApplicationContext(),
            appPreferences.getString(getString(PreferenceConstants.PREF_APPLICATION_FONT_SIZE), "default"));

        registerCustomFonts();

        // Loggers
        if (BuildConfig.DEBUG) {
            plant(new DebugTree());
        } else {
            plant(new ScreenTree());
            plant(new SysLogTree());
        }

        initializeDependencyInjection();

        // Job Manager initialization.
        initializeJobManager();

        // Apply strict primary OS language mapping on cold start without persisting auto-detected OS locale.
        HaokeLocaleHelper.applyToContext(this, new AppSettings(this).getGeneralSettings().getApplicationLanguage());

        // Fix #3117: Never initialize Amplitude SDK or open telemetry connections when opt-in is OFF (default).
        ensureAmplitudeIfOptedIn(this);
    }

    /**
     * Initializes job manager.
     * Implemented as a separate method so that it can be overridden in unit tests.
     */
    public void initializeJobManager() {
        // TODO
    }

    /**
     * Initialize Dagger 2 module(s).
     */
    private void initializeDependencyInjection() {
        // Dependency Injection. IoC
        iocComponent = DaggerMmxComponent.builder()
                .mmxModule(new MmxModule(appInstance))
                .build();
    }

    @Override
    public void onTerminate() {
        super.onTerminate();

        // on terminate is never called
        // ref: http://stackoverflow.com/questions/15162562/application-lifecycle
        Timber.d("Application terminated");
    }

    @Override
    public void attachBaseContext(Context base) {
        super.attachBaseContext(HaokeLocaleHelper.wrap(base));
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        HaokeLocaleHelper.applyToContext(this, new AppSettings(this).getGeneralSettings().getApplicationLanguage());
    }

    // dynamic

    public void initDb(String path) {
        MmxOpenHelper db = createDbInstance(path);

        if (openHelperAtomicReference == null) {
            openHelperAtomicReference = new AtomicReference<>(db);
        } else {
            // close existing db
            MmxOpenHelper oldDb = openHelperAtomicReference.get();
            if (oldDb != null) {
                try {
                    oldDb.close();
                } catch (Exception e) {
                    Timber.e(e, "Error closing existing database");
                }
            }
            openHelperAtomicReference.set(db);
        }
    }

    public void closeDatabase() {
        if (openHelperAtomicReference != null) {
            MmxOpenHelper openHelper = openHelperAtomicReference.get();
            if (openHelper != null) {
                try {
                    openHelper.close();
                } catch (Exception e) {
                    Timber.e(e, "Error closing database helper");
                }
            }
            openHelperAtomicReference.set(null);
        }
    }

    private MmxOpenHelper createDbInstance(String path) {
        if (TextUtils.isEmpty(path)) {
            path = new DatabaseManager(this).getDatabasePath();
        }
        return new MmxOpenHelper(this, path);
    }

    public Locale getAppLocale() {
        return HaokeLocaleHelper.resolveEffectiveLocale(getApplicationContext());
    }

    public boolean setUserName(String userName) {
        return this.setUserName(userName, false);
    }

    /**
     * @param userName the userName to set
     * @param save     update into database
     * @deprecated Use Info Service directly to read and write this value as it is used only in
     * the main activity.
     */
    @Deprecated
    public boolean setUserName(String userName, boolean save) {
        MmexApplication.userName = userName;

        if (save) {
            InfoService service = new InfoService(this.getApplicationContext());
            boolean updateSuccessful = service.setInfoValue(InfoKeys.USERNAME, userName);

            return updateSuccessful;
        }

        return true;
    }

    public String loadUserNameFromDatabase(Context context) {
        try {
            InfoService service = new InfoService(context);
            String username = service.getInfoValue(InfoKeys.USERNAME);
            return TextUtils.isEmpty(username) ? "" : username;
        } catch (Exception e) {
            Timber.e(e, "Error loading username from database");
            return "";
        }
    }

    /**
     * Compute account balance and returns balance
     *
     * @param context Executing context
     * @return total
     */
    public double getSummaryAccounts(Context context) {
        try {
            return getSummaryAccountsInternal(context);
        } catch (Exception e) {
            Timber.e(e, "getting summary accounts");
        }
        return 0;
    }

    /**
     * @return the userName
     */
    public String getUserName() {
        return userName;
    }

//    public boolean isUriAvailable(Context context, Intent intent) {
//        return context.getPackageManager().resolveActivity(intent, 0) != null;
//    }

    /*
        Private
    */

    private double getSummaryAccountsInternal(Context context) {
        double curTotal = 0;

        LookAndFeelSettings settings = new AppSettings(context)
                .getLookAndFeelSettings();
        // compose whereClause
        String where = "";
        // check if show only open accounts
        if (settings.getViewOpenAccounts()) {
            where = "LOWER(STATUS)='open'";
        }
        // check if show fav accounts
        if (settings.getViewFavouriteAccounts()) {
            where = "LOWER(FAVORITEACCT)='true'";
        }
        QueryAccountBills accountBills = new QueryAccountBills(context);
        try (Cursor cursor = context.getContentResolver().query(accountBills.getUri(),
                null,
                where,
                null,
                null)) {
            if (cursor == null) return 0;

            // calculate summary
            while (cursor.moveToNext()) {
                curTotal = curTotal + cursor.getDouble(cursor.getColumnIndexOrThrow(QueryAccountBills.TOTALBASECONVRATE));
            }
        }

        return curTotal;
    }

    private void registerCustomFonts() {

        // Font icons
        Iconics.registerFont(new MMXIconFont());

        // GMD icons
        Iconics.registerFont(new GoogleMaterial());

        // Initialize font icons support.
        String iconFontPath = "fonts/mmex.ttf";
        FontIconTypefaceHolder.init(getAssets(), iconFontPath);
    }
}

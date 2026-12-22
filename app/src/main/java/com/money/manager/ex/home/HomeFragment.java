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
package com.money.manager.ex.home;

import android.animation.ObjectAnimator;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.ContextMenu;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsListView;
import android.widget.Button;
import android.widget.ExpandableListView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.MenuHost;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.Lifecycle;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.Loader;

import com.mikepenz.google_material_typeface_library.GoogleMaterial;
import com.money.manager.ex.haoke.HaokeBillImportActivity;
import com.money.manager.ex.haoke.HaokeDataStore;
import com.money.manager.ex.haoke.HaokeFinanceEngine;
import com.money.manager.ex.haoke.HaokeHealthDashboardActivity;
import com.money.manager.ex.haoke.HaokeLanSyncActivity;
import com.money.manager.ex.haoke.HaokeMotionHelper;
import com.money.manager.ex.haoke.HaokeQuickEntryActivity;
import com.money.manager.ex.Constants;
import com.money.manager.ex.MmexApplication;
import com.money.manager.ex.R;
import com.money.manager.ex.account.AccountEditActivity;
import com.money.manager.ex.account.AccountTypes;
import com.money.manager.ex.common.AmountInputDialog;
import com.money.manager.ex.common.MmxBaseFragmentActivity;
import com.money.manager.ex.common.MmxCursorLoader;
import com.money.manager.ex.common.events.AmountEnteredEvent;
import com.money.manager.ex.core.ContextMenuIds;
import com.money.manager.ex.core.InfoKeys;
import com.money.manager.ex.core.TransactionTypes;
import com.money.manager.ex.core.UIHelper;
import com.money.manager.ex.core.database.DatabaseManager;
import com.money.manager.ex.currency.CurrencyService;
import com.money.manager.ex.database.QueryAccountBills;
import com.money.manager.ex.database.QueryReportIncomeVsExpenses;
import com.money.manager.ex.datalayer.AccountRepository;
import com.money.manager.ex.datalayer.InfoRepositorySql;
import com.money.manager.ex.datalayer.Select;
import com.money.manager.ex.home.events.AccountsTotalLoadedEvent;
import com.money.manager.ex.home.events.RequestAccountFragmentEvent;
import com.money.manager.ex.home.events.RequestPortfolioFragmentEvent;
import com.money.manager.ex.home.events.UsernameLoadedEvent;
import com.money.manager.ex.search.SearchActivity;
import com.money.manager.ex.servicelayer.AccountService;
import com.money.manager.ex.servicelayer.InfoService;
import com.money.manager.ex.settings.AppSettings;
import com.money.manager.ex.settings.LookAndFeelSettings;
import com.money.manager.ex.settings.PreferenceConstants;
import com.money.manager.ex.settings.SettingsActivity;
import com.money.manager.ex.transactions.CheckingTransactionEditActivity;
import com.money.manager.ex.transactions.EditTransactionActivityConstants;
import com.money.manager.ex.transactions.IntentDataParameters;
import com.money.manager.ex.utils.MmxDatabaseUtils;
import com.money.manager.ex.viewmodels.IncomeVsExpenseReportEntity;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;

import javax.inject.Inject;

import dagger.Lazy;
import info.javaperformance.money.Money;
import info.javaperformance.money.MoneyFactory;
import rx.Single;
import rx.SingleSubscriber;
import rx.android.schedulers.AndroidSchedulers;
import rx.schedulers.Schedulers;
import timber.log.Timber;

/**
 * The starting fragment that contains the accounts groups with accounts and their balances.
 */
public class HomeFragment
    extends Fragment
    implements LoaderManager.LoaderCallbacks<Cursor> {

//    private static final long LOADER_USER_NAME = 1;
    private static final int LOADER_ACCOUNT_BILLS = 2;
    private static final int LOADER_INCOME_EXPENSES = 4;

    private static final String TAG_BALANCE_ACCOUNT = "HomeFragment:BalanceAccount";
    private static final String STATE_HIDE_BALANCES = "HomeFragment:HideBalances";
    private static final int REQUEST_BALANCE_ACCOUNT = 1;

    @Inject Lazy<InfoRepositorySql> infoRepositorySqlLazy;
    @Inject Lazy<RecentDatabasesProvider> mDatabasesLazy;

    private CurrencyService mCurrencyService;
    private boolean mHideReconciled;
    private boolean mHideBalances;
    private boolean mHideBalancesSetManually = false;

    // This is the collapsible list of account groups with accounts.
    private ExpandableListView mExpandableListView;
    private ViewGroup linearHome, linearFooter, linearWelcome;
    private View mHeroHeaderView, mMonthlyFooterView;
    private TextView txtTotalAccounts, txtFooterSummary, txtFooterSummaryReconciled;
    private TextView txtHeroNetWorthValue, txtHeroAssetsValue, txtHeroDebtValue;
    private TextView txtMonthlyHeaderTitle, txtMonthlySavingsRate;
    private ProgressBar prgAccountBills;
    private TextView mFloatingActionButton;
    private HomeAccountsExpandableAdapter mAccountsAdapter;
    private double mGrandAssets = 0.0;
    private double mGrandDebt = 0.0;
    private boolean mEntrancePlayed = false;

    /**
     * List of account types in lowercase (i.e. checking, investment, ...)
     */
    private final List<String> mAccountTypes = new ArrayList<>();
    private final HashMap<String, List<QueryAccountBills>> mAccountsByType = new HashMap<>();
    private final HashMap<String, QueryAccountBills> mTotalsByType = new HashMap<>();

    private Money mGrandTotal = MoneyFactory.fromDouble(0);
    private Money mGrandReconciled = MoneyFactory.fromDouble(0);

    long accountBalancedId = Constants.NOT_SET;
    private QueryAccountBills accountBeingBalanced = null;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        MmexApplication.getApp().iocComponent.inject(this);

        mCurrencyService = new CurrencyService(getActivity().getApplicationContext());

        refreshSettings();

        // The fragment is using a custom option in the actionbar menu.
        // setHasOptionsMenu(true);

        // restore number input binaryDialog reference, if any
        if (savedInstanceState != null) {
            this.accountBalancedId = savedInstanceState.getLong(TAG_BALANCE_ACCOUNT);
            if (savedInstanceState.containsKey(STATE_HIDE_BALANCES)) {
                mHideBalances = savedInstanceState.getBoolean(STATE_HIDE_BALANCES);
                mHideBalancesSetManually = true;
            }
        }
    }

    private void setupMenuProviders() {
        MenuHost menuHost = requireActivity();

        // MenuProvider comune
        menuHost.addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
                old_onCreateOptionsMenu(menu, menuInflater);

                UIHelper uiHelper = new UIHelper(getActivity());
                MenuItem searchItem = menu.findItem(R.id.menu_search);
                if (searchItem != null) {
                    searchItem.setIcon(uiHelper.getIcon(GoogleMaterial.Icon.gmd_search));
                }

                MenuItem hideBalancesItem = menu.findItem(R.id.menu_hide_balances);
                if (hideBalancesItem != null) {
                    hideBalancesItem.setIcon(uiHelper.getIcon(mHideBalances ?
                            GoogleMaterial.Icon.gmd_visibility : GoogleMaterial.Icon.gmd_visibility_off));
                    hideBalancesItem.setTitle(mHideBalances ? R.string.show_balances : R.string.hide_balances);
                }
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
                return old_onOptionsItemSelected(menuItem);
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);

        // Chiamata al metodo che le classi derivate possono sovrascrivere
        addCustomMenuProviders(menuHost);
    }

    // Metodo hook che le classi derivate possono sovrascrivere
    protected void addCustomMenuProviders(MenuHost menuHost) {
        // Implementazione di default vuota
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        if (container == null) return null;

        // inflate layout
        View view = inflater.inflate(R.layout.home_fragment, container, false);

        linearHome = view.findViewById(R.id.linearLayoutHome);
        txtTotalAccounts = view.findViewById(R.id.textViewTotalAccounts);

        createWelcomeView(view);

        setUpAccountsList(view);

        prgAccountBills = view.findViewById(R.id.progressAccountBills);

        mFloatingActionButton = view.findViewById(R.id.fab);
        if (mFloatingActionButton != null) {
            mFloatingActionButton.setText(HaokeDataStore.tr(getActivity(), "+ 记一笔", "+ Add"));
            HaokeMotionHelper.attachPressScale(mFloatingActionButton, 0.95f);
            mFloatingActionButton.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent intent = new Intent(getActivity(), CheckingTransactionEditActivity.class);
                    intent.putExtra(EditTransactionActivityConstants.KEY_TRANS_SOURCE, "HomeFragment.java");
                    intent.setAction(Intent.ACTION_INSERT);
                    startActivity(intent);
                }
            });
        }

        return view;
    }

    @Override
    public void onViewCreated(View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        setupMenuProviders();

        mExpandableListView.setOnScrollListener(new AbsListView.OnScrollListener() {
            private boolean isFabVisible = true;
            private int lastFirstVisible = 0;

            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                if (firstVisibleItem > lastFirstVisible && firstVisibleItem > 0 && isFabVisible) {
                    hideFab();
                    isFabVisible = false;
                } else if ((firstVisibleItem < lastFirstVisible || firstVisibleItem == 0) && !isFabVisible) {
                    showFab();
                    isFabVisible = true;
                }
                lastFirstVisible = firstVisibleItem;
            }
        });
    }

    @Override
    public void onStart() {
        super.onStart();

        EventBus.getDefault().register(this);
    }

    @Override
    public void onStop() {
        EventBus.getDefault().unregister(this);

        super.onStop();
    }

    // Loader event handlers

    @Override
    public Loader<Cursor> onCreateLoader(int id, Bundle args) {
        MmxCursorLoader result;
        Select query;

        switch (id) {
            case LOADER_ACCOUNT_BILLS:
                setListViewAccountBillsVisible(false);

                LookAndFeelSettings settings = new AppSettings(getContext()).getLookAndFeelSettings();
                // compose whereClause
                String where = "";
                // check if show only open accounts
                if (settings.getViewOpenAccounts()) {
                    where = "LOWER(" + QueryAccountBills.STATUS + ")='open'";
                }
                // check if show fav accounts
                if (settings.getViewFavouriteAccounts()) {
                    where = "LOWER(" + QueryAccountBills.FAVORITEACCT + ")='true'";
                }

                QueryAccountBills queryAccountBills = new QueryAccountBills(getActivity());
                query = new Select(queryAccountBills.getAllColumns())
                    .where(where)
                    .orderBy(QueryAccountBills.ACCOUNTTYPE + ", upper(" + QueryAccountBills.ACCOUNTNAME + ")");

                result = new MmxCursorLoader(getActivity(), queryAccountBills.getUri(), query);
                break;

            case LOADER_INCOME_EXPENSES:
                // todo: Get custom period. pref_income_expense_footer_period
//                String period = new AppSettings(getContext()).getBehaviourSettings().getIncomeExpensePeriod();
//                String transactionsFilter = generator.getWhereClauseForPeriod(period);
//                report.filterTransactionsSource(transactionsFilter);

                String whereStatement =
                    IncomeVsExpenseReportEntity.Month + "="
                    + (Calendar.getInstance().get(Calendar.MONTH) + 1) +
                        " AND " +
                        IncomeVsExpenseReportEntity.YEAR + "=" +
                            Calendar.getInstance().get(Calendar.YEAR);

                QueryReportIncomeVsExpenses report = new QueryReportIncomeVsExpenses(getActivity());
                query = new Select(report.getAllColumns())
                        .where(whereStatement);
                result = new MmxCursorLoader(getActivity(), report.getUri(), query);
                break;

            default:
                result = null;
        }
        return  result;
    }

    @Override
    public void onLoaderReset(Loader<Cursor> loader) {
        if (loader.getId() == LOADER_ACCOUNT_BILLS) {
            txtTotalAccounts.setText(mHideBalances ? "****" : mCurrencyService.getBaseCurrencyFormatted(MoneyFactory.fromString("0")));
            setListViewAccountBillsVisible(false);
            mAccountsByType.clear();
            mTotalsByType.clear();
            mAccountTypes.clear();
        }
    }

    @Override
    public void onLoadFinished(Loader<Cursor> loader, Cursor data) {
        switch (loader.getId()) {
            case LOADER_ACCOUNT_BILLS:
                try {
                    renderAccountsList(data);
                } catch (Exception e) {
                    Timber.e(e, "rendering account list");
                }

                // set total for accounts in the main Drawer.
                EventBus.getDefault().post(new AccountsTotalLoadedEvent(txtTotalAccounts.getText().toString()));
                break;

            case LOADER_INCOME_EXPENSES:
                double income = 0, expenses = 0;
                if (data != null) {
                    while (data.moveToNext()) {
                        expenses = data.getDouble(data.getColumnIndexOrThrow(IncomeVsExpenseReportEntity.Expenses));
                        income = data.getDouble(data.getColumnIndexOrThrow(IncomeVsExpenseReportEntity.Income));
                    }
                }
                View scope = mMonthlyFooterView != null ? mMonthlyFooterView : getView();
                if (scope == null) break;
                TextView txtIncome = scope.findViewById(R.id.textViewIncome);
                TextView txtExpenses = scope.findViewById(R.id.textViewExpenses);
                TextView txtDifference = scope.findViewById(R.id.textViewDifference);
                double absExp = Math.abs(expenses);
                double diff = income - absExp;

                // Dynamic localized month header + live savings rate pill
                if (txtMonthlyHeaderTitle != null) {
                    Calendar cal = Calendar.getInstance();
                    int y = cal.get(Calendar.YEAR);
                    int m = cal.get(Calendar.MONTH) + 1;
                    txtMonthlyHeaderTitle.setText(HaokeDataStore.tr(getActivity(),
                            y + "年" + m + "月收支与预算",
                            String.format(java.util.Locale.US, "%04d-%02d Cash Flow & Budget", y, m)));
                }
                if (txtMonthlySavingsRate != null) {
                    if (income > 0.005 && !mHideBalances) {
                        double rate = ((income - absExp) / income) * 100.0;
                        txtMonthlySavingsRate.setText(HaokeDataStore.tr(getActivity(),
                                String.format(java.util.Locale.US, "结余率 %.1f%%", rate),
                                String.format(java.util.Locale.US, "Save %.1f%%", rate)));
                        txtMonthlySavingsRate.setVisibility(View.VISIBLE);
                    } else {
                        txtMonthlySavingsRate.setVisibility(View.GONE);
                    }
                }

                // set value
                if (txtIncome != null)
                    txtIncome.setText(mHideBalances ? "****" : mCurrencyService.getCurrencyFormatted(mCurrencyService.getBaseCurrencyId(),
                            MoneyFactory.fromDouble(income)));
                if (txtExpenses != null)
                    txtExpenses.setText(mHideBalances ? "****" : mCurrencyService.getCurrencyFormatted(mCurrencyService.getBaseCurrencyId(),
                            MoneyFactory.fromDouble(absExp)));
                if (txtDifference != null) {
                    String diffText = mHideBalances ? "****" : mCurrencyService.getCurrencyFormatted(mCurrencyService.getBaseCurrencyId(),
                            MoneyFactory.fromDouble(diff));
                    if (!mHideBalances && diff > 0 && !diffText.startsWith("+")) {
                        diffText = "+" + diffText;
                    }
                    txtDifference.setText(diffText);
                    boolean dark = new UIHelper(getActivity()).isUsingDarkTheme();
                    int diffColor = diff < 0
                            ? ContextCompat.getColor(getActivity(), dark ? R.color.haoke_c_expense_dark : R.color.haoke_c_expense_light)
                            : ContextCompat.getColor(getActivity(), dark ? R.color.haoke_c_income_dark : R.color.haoke_c_income_light);
                    txtDifference.setTextColor(diffColor);
                }
                // manage progressbar
                final ProgressBar barIncome = scope.findViewById(R.id.progressBarIncome);
                final ProgressBar barExpenses = scope.findViewById(R.id.progressBarExpenses);

                if (barIncome != null && barExpenses != null) {
                    int maxVal = Math.max(1, (int) Math.round(Math.max(Math.abs(income), absExp) * 100.0));
                    int incProg = (int) Math.round(Math.abs(income) * 100.0);
                    int expProg = (int) Math.round(absExp * 100.0);
                    barIncome.setMax(maxVal);
                    barExpenses.setMax(maxVal);

                    if (HaokeMotionHelper.isReducedMotion(getActivity())) {
                        barIncome.setProgress(incProg);
                        barExpenses.setProgress(expProg);
                    } else {
                        ObjectAnimator animationIncome = ObjectAnimator.ofInt(barIncome, "progress", incProg);
                        animationIncome.setDuration(420);
                        animationIncome.setInterpolator(new DecelerateInterpolator(1.6f));
                        animationIncome.start();

                        ObjectAnimator animationExpenses = ObjectAnimator.ofInt(barExpenses, "progress", expProg);
                        animationExpenses.setDuration(420);
                        animationExpenses.setInterpolator(new DecelerateInterpolator(1.6f));
                        animationExpenses.start();
                    }
                }
                break;
        }

        // Close the cursor.
        MmxDatabaseUtils.closeCursor(data);
    }

    // Menu

    public void old_onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        inflater.inflate(R.menu.home_menu, menu);
    }

    public boolean old_onOptionsItemSelected(MenuItem item) {
        boolean result = false;

        if (item.getItemId() == R.id.menu_search) {
            startActivity(new Intent(getActivity(), SearchActivity.class));
            return true;
        } else if (item.getItemId() == R.id.menu_hide_balances) {
            mHideBalances = !mHideBalances;
            mHideBalancesSetManually = true;

            UIHelper uiHelper = new UIHelper(getActivity());
            item.setIcon(uiHelper.getIcon(mHideBalances ?
                    GoogleMaterial.Icon.gmd_visibility : GoogleMaterial.Icon.gmd_visibility_off));
            item.setTitle(mHideBalances ? R.string.show_balances : R.string.hide_balances);

            HaokeMotionHelper.pulsePrivacySwap(txtHeroNetWorthValue, txtHeroAssetsValue, txtHeroDebtValue);

            // Refresh the loaders to update the UI
            startLoaders();
            return true;
        }

            return false;
    }

    // End menu.

    @Override
    public void onResume() {
        super.onResume();

        refreshSettings();

        // Toolbar
        FragmentActivity parent = getActivity();
        if (parent instanceof AppCompatActivity) {
            AppCompatActivity activity = (AppCompatActivity) getActivity();

            // show title
            Objects.requireNonNull(activity.getSupportActionBar()).setDisplayShowTitleEnabled(true);

            String dbPath = new AppSettings(activity).getDatabaseSettings().getDatabasePath();
            if (dbPath != null && !dbPath.isEmpty()) {
                DatabaseMetadata metadata = mDatabasesLazy.get().get(dbPath);
                if (metadata != null && metadata.isRemoteSyncServer() && !TextUtils.isEmpty(metadata.remotePath)) {
                    String type = metadata.getRemoteServerType(); // "pocketbase"
                    // String url  = metadata.getRemoteURL();         // "server" or "server:8090"
                    // activity.getSupportActionBar().setSubtitle(type + " @ " + url);
                    activity.getSupportActionBar().setSubtitle(type + ":" + Paths.get(dbPath).getFileName().toString());
                } else {
                    activity.getSupportActionBar().setSubtitle(Paths.get(dbPath).getFileName().toString());
                }
            } else {
                activity.getSupportActionBar().setSubtitle(R.string.path_database_not_exists);
            }
        }

        // reload data.
        startLoaders();
    }

    // Context menu

    /**
     * Context menu for account entries.
     */
    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
        super.onCreateContextMenu(menu, v, menuInfo);

        if (!(v instanceof ExpandableListView)) return;

        ExpandableListView.ExpandableListContextMenuInfo info =
                (ExpandableListView.ExpandableListContextMenuInfo) menuInfo;
        int type = ExpandableListView.getPackedPositionType(info.packedPosition);
        int groupPosition = ExpandableListView.getPackedPositionGroup(info.packedPosition);
        int childPosition = ExpandableListView.getPackedPositionChild(info.packedPosition);

        // ignore long-press on group items.
        if (type != ExpandableListView.PACKED_POSITION_TYPE_CHILD) return;

        // get adapter.
        HomeAccountsExpandableAdapter accountsAdapter = (HomeAccountsExpandableAdapter) mExpandableListView.getExpandableListAdapter();
        Object childItem = accountsAdapter.getChild(groupPosition, childPosition);
        QueryAccountBills account = (QueryAccountBills) childItem;

//        menu.setHeaderIcon(android.R.drawable.ic_menu_manage);
        menu.setHeaderTitle(account.getAccountName());
        String[] menuItems = getResources().getStringArray(R.array.context_menu_account_dashboard);
        for(String menuItem : menuItems) {
            menu.add(menuItem);
        }

        // balance account should work only for transaction accounts.
        AccountService service = new AccountService(getActivity());
        List<String> accountTypes = service.getTransactionAccountTypeNames();
        String accountType = account.getAccountType();
        if (accountTypes.contains(accountType)) {
            menu.add(R.string.balance_account);
        }

        // Investment menu items.
        if (accountType.equals(AccountTypes.INVESTMENT.toString())) {
            menu.add(Menu.NONE, ContextMenuIds.Portfolio.getId(), 0, getString(R.string.portfolio));
            menu.add(Menu.NONE, ContextMenuIds.CASH_LEDGER.getId(), 0, getString(R.string.cash_ledger));
        }
    }

    @Override
    public boolean onContextItemSelected(android.view.MenuItem item) {
        boolean result = false;

        // get account id
        QueryAccountBills account = getSelectedAccount(item);
        if (account == null) return false;

        long accountId = account.getAccountId();

        // get the action
        String menuItemTitle = item.getTitle().toString();
        
        if (menuItemTitle.equalsIgnoreCase(getString(R.string.edit))) {
            Intent intent = new Intent(getActivity(), AccountEditActivity.class);
            intent.putExtra(AccountEditActivity.KEY_ACCOUNT_ID, accountId);
            intent.setAction(Intent.ACTION_EDIT);
            startActivity(intent);

            result = true;
        }
        else if (menuItemTitle.equalsIgnoreCase(getString(R.string.balance_account))) {
            startBalanceAccount(account);
        }
        else if (menuItemTitle.equalsIgnoreCase(getString(R.string.portfolio))) {
            EventBus.getDefault().post(new RequestPortfolioFragmentEvent(accountId));
        }
        else if (menuItemTitle.equalsIgnoreCase(getString(R.string.cash_ledger))) {
            EventBus.getDefault().post(new RequestAccountFragmentEvent(accountId));
        }

        return result;
    }

    // Other

    @Override
    public void onSaveInstanceState(Bundle outState) {
        outState.putLong(TAG_BALANCE_ACCOUNT, this.accountBalancedId);
        outState.putBoolean(STATE_HIDE_BALANCES, mHideBalances);
    }

    // Events

    @Subscribe
    public void onEvent(AmountEnteredEvent event) {
        QueryAccountBills account = this.getAccountBeingBalanced();
        Money currentBalance = MoneyFactory.fromDouble(account.getTotal());

        // calculate the diff.
        Money newBalance = event.amount;
        if (newBalance.compareTo(currentBalance) == 0) return;

        Money difference;
        TransactionTypes transactionType;

        if (newBalance.compareTo(currentBalance) > 0) {
            // new balance > current balance
            difference = newBalance.subtract(currentBalance);
            transactionType = TransactionTypes.Deposit;
        } else {
            // new balance < current balance
            difference = currentBalance.subtract(newBalance);
            transactionType = TransactionTypes.Withdrawal;
        }

        // open a new transaction screen to create a transaction to balance to the entered amount.
        Intent intent = new Intent(getContext(), CheckingTransactionEditActivity.class);
        intent.setAction(Intent.ACTION_INSERT);
        intent.putExtra(EditTransactionActivityConstants.KEY_TRANS_SOURCE, "HomeFragment.java");

        // add balance and transaction type and payee
        IntentDataParameters params = new IntentDataParameters();
        params.accountName = account.getAccountName();
        params.transactionType = transactionType;
        params.payeeName = getContext().getString(R.string.balance_adjustment);
        params.amount = difference;
        params.categoryName = getContext().getString(R.string.cash);
        intent.setData(params.toUri());

        getContext().startActivity(intent);
    }

    // Public

    public void startLoaders() {
        if (!isAdded() || isStateSaved()) {
            return;
        }

        LoaderManager loaderManager = getLoaderManager();
//        loaderManager.restartLoader(LOADER_USER_NAME, null, this);
        loadUsername();
        loaderManager.restartLoader(LOADER_ACCOUNT_BILLS, null, this);
        loaderManager.restartLoader(LOADER_INCOME_EXPENSES, null, this);
    }

    public void startBalanceAccount(QueryAccountBills account) {
        setAccountBeingBalanced(account);

        // get the amount via input binaryDialog.
        long currencyId = account.getCurrencyId();

        AmountInputDialog dialog = AmountInputDialog.getInstance(REQUEST_BALANCE_ACCOUNT,
                MoneyFactory.fromString("0"), currencyId, true);
        dialog.setTargetFragment(this, REQUEST_BALANCE_ACCOUNT);
        dialog.show(getActivity().getSupportFragmentManager(), TAG_BALANCE_ACCOUNT);

        // the task continues in onFinishedInputAmountDialog
    }

    // Private custom methods.

    private void addFooterToExpandableListView(double curTotal, double curReconciled) {
        String formattedTotal = mHideBalances ? "****" : mCurrencyService.getBaseCurrencyFormatted(MoneyFactory.fromDouble(curTotal));
        txtTotalAccounts.setText(formattedTotal);

        if (txtHeroNetWorthValue != null) {
            txtHeroNetWorthValue.setText(formattedTotal);
        }
        if (txtHeroAssetsValue != null) {
            txtHeroAssetsValue.setText(mHideBalances ? "****"
                    : mCurrencyService.getBaseCurrencyFormatted(MoneyFactory.fromDouble(mGrandAssets)));
        }
        if (txtHeroDebtValue != null) {
            txtHeroDebtValue.setText(mHideBalances ? "****"
                    : mCurrencyService.getBaseCurrencyFormatted(MoneyFactory.fromDouble(mGrandDebt)));
        }
    }

    private void createWelcomeView(View view) {
        linearWelcome = view.findViewById(R.id.linearLayoutWelcome);

        // basic preferences
        Button buttonSettings = view.findViewById(R.id.buttonSettings);
        if (buttonSettings != null) {
            buttonSettings.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(new Intent(getActivity(), SettingsActivity.class));
                }
            });
        }

        // Show current database
        TextView currentDatabaseTextView = view.findViewById(R.id.currentDatabaseTextView);
        if (currentDatabaseTextView != null) {
            String path = new DatabaseManager(getContext()).getDatabasePath();
            currentDatabaseTextView.setText(path);
        }

        // add account button
        Button btnAddAccount = view.findViewById(R.id.buttonAddAccount);
        if (btnAddAccount != null) {
            btnAddAccount.setOnClickListener(new OnClickListener() {

                @Override
                public void onClick(View v) {
                    Intent intent = new Intent(getActivity(), AccountEditActivity.class);
                    intent.setAction(Intent.ACTION_INSERT);
                    startActivity(intent);
                }
            });
        }
    }

    private QueryAccountBills getAccountBeingBalanced() {
        if (this.accountBeingBalanced == null) {
            AccountRepository repository = new AccountRepository(getContext());
            this.accountBeingBalanced = repository.loadAccountBills(this.accountBalancedId);
        }
        return this.accountBeingBalanced;
    }

    /**
     * Load username on the background thread, set the username and then fire an event.
     * This should be moved to the MainActivity, which actually handles the event and updates the UI.
     */
    private void loadUsername() {
        ((MmxBaseFragmentActivity) getActivity()).compositeSubscription.add(
        Single.fromCallable(new Callable<String>() {
            @Override
            public String call() throws Exception {
                InfoService infoService = new InfoService(getActivity());
                return infoService.getInfoValue(InfoKeys.USERNAME);
            }
        })
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(new SingleSubscriber<String>() {
                @Override
                public void onSuccess(String value) {
                    MmexApplication.getApp().setUserName(value);
                    EventBus.getDefault().post(new UsernameLoadedEvent());
                }

                @Override
                public void onError(Throwable error) {
                    Timber.e(error, "error loading username");
                }
            })
        );
    }

    private void setAccountBeingBalanced(QueryAccountBills account) {
        this.accountBeingBalanced = account;
        accountBalancedId = account.getAccountId();
    }

    /**
     * @param visible if visible set true show the listview; false show progressbar
     */
    private void setListViewAccountBillsVisible(boolean visible) {
        if (visible) {
            mExpandableListView.setVisibility(View.VISIBLE);
            prgAccountBills.setVisibility(View.GONE);
        } else {
            mExpandableListView.setVisibility(View.GONE);
            prgAccountBills.setVisibility(View.VISIBLE);
        }
    }

    private void setUpAccountsList(View view) {
        mExpandableListView = getExpandableListView(view);
        setupFrostedHeaderAndFooter();

        // Handle clicking on an account.
        mExpandableListView.setOnChildClickListener(new ExpandableListView.OnChildClickListener() {
            @Override
            public boolean onChildClick(ExpandableListView parent, View v, int groupPosition,
                                        int childPosition, long id) {
                QueryAccountBills selectedAccount = mAccountsByType.get(mAccountTypes.get(groupPosition))
                        .get(childPosition);
                if (selectedAccount == null) return false;

                long accountId = selectedAccount.getAccountId();
                String accountType = mAccountTypes.get(groupPosition);

                Object event;

                if (accountType.equalsIgnoreCase(AccountTypes.INVESTMENT.toString())) {
                    event = new RequestPortfolioFragmentEvent(accountId);
                } else {
                    event = new RequestAccountFragmentEvent(accountId);
                }
                EventBus.getDefault().post(event);
                return true;
            }
        });

        // store preferences when groups are collapsed/expanded
        mExpandableListView.setOnGroupCollapseListener(new ExpandableListView.OnGroupCollapseListener() {
            @Override
            public void onGroupCollapse(int groupPosition) {
                // update collapsed group setting
                final boolean groupVisible = false;
                // update each group visibility into its own preferences.
                AppSettings settings = new AppSettings(getActivity());
                String key = getSettingsKeyFromGroupPosition(groupPosition);
                // store value.
                settings.set(key, groupVisible);
            }
        });
        mExpandableListView.setOnGroupExpandListener(new ExpandableListView.OnGroupExpandListener() {
            @Override
            public void onGroupExpand(int groupPosition) {
                // update expanded group setting
                final boolean groupVisible = true;
                // update each group visibility into its own preferences.
                AppSettings settings = new AppSettings(getActivity());
                String key = getSettingsKeyFromGroupPosition(groupPosition);
                // store value.
                settings.set(key, groupVisible);
            }
        });

        registerForContextMenu(mExpandableListView);
    }

    private String getSettingsKeyFromGroupPosition(int groupPosition) {
        // get group name from position
        String accountType = mAccountTypes.get(groupPosition);
        String key = getActivity().getString(PreferenceConstants.PREF_DASHBOARD_GROUP_VISIBLE);
        key += "-" + accountType;

        return key;
    }

    private void setVisibilityOfAccountGroups() {
        // set visibility of the account groups.
        AppSettings settings = new AppSettings(getContext());
        // Expand groups based on their visibility preferences.
        for (int i = 0; i < mAccountTypes.size(); i++) {
            // Check saved visibility preferences. Some groups might be collapsed.
            String key = getSettingsKeyFromGroupPosition(i);
            boolean expanded = settings.get(key, true);

            if(expanded) {
                mExpandableListView.expandGroup(i);
            }
        }
    }

    private QueryAccountBills getSelectedAccount(android.view.MenuItem item){
        ExpandableListView.ExpandableListContextMenuInfo info = null;
        ContextMenu.ContextMenuInfo menuInfo = item.getMenuInfo();
        // clicking any context item in child fragments will also come here. We need only
        // the context menu items from the Home fragment.
        if (menuInfo instanceof ExpandableListView.ExpandableListContextMenuInfo) {
            info = (ExpandableListView.ExpandableListContextMenuInfo) menuInfo;
        }
        if (info == null) return null;

        int groupPos, childPos;
        int type = ExpandableListView.getPackedPositionType(info.packedPosition);
        if (type != ExpandableListView.PACKED_POSITION_TYPE_CHILD) return null;

        // Get the account.

        groupPos = ExpandableListView.getPackedPositionGroup(info.packedPosition);
        childPos = ExpandableListView.getPackedPositionChild(info.packedPosition);

        HomeAccountsExpandableAdapter accountsAdapter = (HomeAccountsExpandableAdapter) mExpandableListView.getExpandableListAdapter();
        QueryAccountBills account = null;
        try {
            account = (QueryAccountBills) accountsAdapter.getChild(groupPos, childPos);
        } catch (Exception e) {
            Timber.e(e, "getting the selected account id");
        }

        return account;
    }

    private void setupFrostedHeaderAndFooter() {
        if (getActivity() == null || mExpandableListView == null) return;
        LayoutInflater inflater = getActivity().getLayoutInflater();
        boolean isDark = new UIHelper(getActivity()).isUsingDarkTheme();

        if (mHeroHeaderView == null) {
            mHeroHeaderView = inflater.inflate(R.layout.haoke_home_header, mExpandableListView, false);

            TextView lblNetWorth = mHeroHeaderView.findViewById(R.id.txtHeroNetWorthLabel);
            TextView badgeOffline = mHeroHeaderView.findViewById(R.id.txtHeroOfflineBadge);
            TextView lblAssets = mHeroHeaderView.findViewById(R.id.txtHeroAssetsLabel);
            TextView lblDebt = mHeroHeaderView.findViewById(R.id.txtHeroDebtLabel);
            txtHeroNetWorthValue = mHeroHeaderView.findViewById(R.id.txtHeroNetWorthValue);
            txtHeroAssetsValue = mHeroHeaderView.findViewById(R.id.txtHeroAssetsValue);
            txtHeroDebtValue = mHeroHeaderView.findViewById(R.id.txtHeroDebtValue);

            lblNetWorth.setText(HaokeDataStore.tr(getActivity(), "净资产总计（已对账）", "Net Worth (Reconciled)"));
            badgeOffline.setText(HaokeDataStore.tr(getActivity(), "本地离线", "Local Offline"));
            lblAssets.setText(HaokeDataStore.tr(getActivity(), "总资产", "Assets"));
            lblDebt.setText(HaokeDataStore.tr(getActivity(), "信用负债", "Debt"));

            ((TextView) mHeroHeaderView.findViewById(R.id.txtTileQuickTitle)).setText(HaokeDataStore.tr(getActivity(), "极速记账", "Quick Entry"));
            ((TextView) mHeroHeaderView.findViewById(R.id.txtTileQuickSub)).setText(HaokeDataStore.tr(getActivity(), "模板/短信", "Templates/SMS"));
            ((TextView) mHeroHeaderView.findViewById(R.id.txtTileImportTitle)).setText(HaokeDataStore.tr(getActivity(), "账单导入", "Bill Import"));
            ((TextView) mHeroHeaderView.findViewById(R.id.txtTileImportSub)).setText(HaokeDataStore.tr(getActivity(), "微信/支付宝", "WeChat/Alipay"));
            ((TextView) mHeroHeaderView.findViewById(R.id.txtTileHealthTitle)).setText(HaokeDataStore.tr(getActivity(), "健康体检", "Health Check"));
            ((TextView) mHeroHeaderView.findViewById(R.id.txtTileHealthSub)).setText(HaokeDataStore.tr(getActivity(), "预算预警", "Budget Alerts"));
            ((TextView) mHeroHeaderView.findViewById(R.id.txtTileSyncTitle)).setText(HaokeDataStore.tr(getActivity(), "局域网同步", "LAN Sync"));
            ((TextView) mHeroHeaderView.findViewById(R.id.txtTileSyncSub)).setText(HaokeDataStore.tr(getActivity(), "免云直连", "Zero Cloud"));

            View t1 = mHeroHeaderView.findViewById(R.id.tileQuickEntry);
            View t2 = mHeroHeaderView.findViewById(R.id.tileBillImport);
            View t3 = mHeroHeaderView.findViewById(R.id.tileHealthCheck);
            View t4 = mHeroHeaderView.findViewById(R.id.tileLanSync);
            HaokeMotionHelper.attachPressScale(t1, 0.975f);
            HaokeMotionHelper.attachPressScale(t2, 0.975f);
            HaokeMotionHelper.attachPressScale(t3, 0.975f);
            HaokeMotionHelper.attachPressScale(t4, 0.975f);

            t1.setOnClickListener(v -> startActivity(new Intent(getActivity(), HaokeQuickEntryActivity.class)));
            t2.setOnClickListener(v -> startActivity(new Intent(getActivity(), HaokeBillImportActivity.class)));
            t3.setOnClickListener(v -> startActivity(new Intent(getActivity(), HaokeHealthDashboardActivity.class)));
            t4.setOnClickListener(v -> startActivity(new Intent(getActivity(), HaokeLanSyncActivity.class)));

            View topCap = mHeroHeaderView.findViewById(R.id.haokeAccountsCardTopCap);
            if (topCap != null) {
                topCap.setBackgroundResource(isDark
                        ? R.drawable.bg_haoke_card_cap_top_dark
                        : R.drawable.bg_haoke_card_cap_top_light);
            }

            mExpandableListView.addHeaderView(mHeroHeaderView, null, false);

            if (!mEntrancePlayed) {
                mEntrancePlayed = true;
                HaokeMotionHelper.playEntrance(mHeroHeaderView.findViewById(R.id.haokeHeroCard), 0);
                HaokeMotionHelper.playEntrance(mHeroHeaderView.findViewById(R.id.haokeQuickGridRow1), 1);
                HaokeMotionHelper.playEntrance(mHeroHeaderView.findViewById(R.id.haokeQuickGridRow2), 2);
            }
        }

        if (mMonthlyFooterView == null) {
            mMonthlyFooterView = inflater.inflate(R.layout.haoke_home_footer, mExpandableListView, false);
            txtMonthlyHeaderTitle = mMonthlyFooterView.findViewById(R.id.txtMonthlyHeaderTitle);
            txtMonthlySavingsRate = mMonthlyFooterView.findViewById(R.id.txtMonthlySavingsRate);
            View bottomCap = mMonthlyFooterView.findViewById(R.id.haokeAccountsCardBottomCap);
            if (bottomCap != null) {
                bottomCap.setBackgroundResource(isDark
                        ? R.drawable.bg_haoke_card_cap_bottom_dark
                        : R.drawable.bg_haoke_card_cap_bottom_light);
            }
            View monthlyCard = mMonthlyFooterView.findViewById(R.id.haokeMonthlyCard);
            HaokeMotionHelper.attachPressScale(monthlyCard, 0.985f);
            mExpandableListView.addFooterView(mMonthlyFooterView, null, false);
        }
    }

    private void loadCreditCardBadgesAsync() {
        final FragmentActivity act = getActivity();
        if (act == null || mAccountsAdapter == null) return;
        final android.content.Context appCtx = act.getApplicationContext();
        HaokeDataStore.IO_EXECUTOR.execute(() -> {
            try {
                List<HaokeFinanceEngine.CreditCardSummary> summaries =
                        HaokeFinanceEngine.computeCreditCardSummaries(appCtx);
                if (summaries == null || summaries.isEmpty()) return;
                final HashMap<Long, HomeAccountsExpandableAdapter.CreditBadge> map = new HashMap<>();
                for (HaokeFinanceEngine.CreditCardSummary s : summaries) {
                    if (s == null || s.config == null) continue;
                    String label;
                    if (s.isBestCardToday && s.interestFreeDaysToday > 0) {
                        label = HaokeDataStore.tr(appCtx,
                                "免息" + s.interestFreeDaysToday + "天★",
                                s.interestFreeDaysToday + "d Free ★");
                        map.put(s.config.accountId, new HomeAccountsExpandableAdapter.CreditBadge(label, true));
                    } else if (s.daysUntilDue >= 0) {
                        label = HaokeDataStore.tr(appCtx,
                                s.daysUntilDue + "天后还款",
                                "Due " + s.daysUntilDue + "d");
                        map.put(s.config.accountId, new HomeAccountsExpandableAdapter.CreditBadge(label, false));
                    }
                }
                HaokeDataStore.MAIN_HANDLER.post(() -> {
                    if (isAdded() && mAccountsAdapter != null) {
                        mAccountsAdapter.setCreditBadges(map);
                    }
                });
            } catch (Exception e) {
                Timber.w(e, "loading credit card badges");
            }
        });
    }

    private void renderAccountsList(Cursor cursor) {
        linearHome.setVisibility(cursor != null && cursor.getCount() > 0 ? View.VISIBLE : View.GONE);
        linearWelcome.setVisibility(linearHome.getVisibility() == View.GONE ? View.VISIBLE : View.GONE);

        mAccountsByType.clear();
        mTotalsByType.clear();
        mAccountTypes.clear();
        mGrandTotal = MoneyFactory.fromDouble(0);
        mGrandReconciled = MoneyFactory.fromDouble(0);
        mGrandAssets = 0.0;
        mGrandDebt = 0.0;

        // display individual accounts with balances
        if (cursor != null) {
            showAccountTotals(cursor);
        }

        // write accounts total & Hero card numbers
        addFooterToExpandableListView(mGrandTotal.toDouble(), mGrandReconciled.toDouble());

        // create adapter
        mAccountsAdapter = new HomeAccountsExpandableAdapter(getActivity(),
                mAccountTypes, mAccountsByType, mTotalsByType, mHideReconciled, mHideBalances);
        // set adapter and shown
        mExpandableListView.setAdapter(mAccountsAdapter);
        loadCreditCardBadgesAsync();

        setVisibilityOfAccountGroups();
        setListViewAccountBillsVisible(true);
    }

    private void showAccountTotals(Cursor cursor) {
        while (cursor.moveToNext()) {
            QueryAccountBills accountTransaction = new QueryAccountBills(getActivity());
            accountTransaction.setValueFromCursor(cursor);

            if (accountTransaction.getAccountType().equalsIgnoreCase(AccountTypes.SHARES.toString())) {
                continue; // ignore stock account
            }

            double total = accountTransaction.getTotalBaseConvRate();
            double totalReconciled = accountTransaction.getReconciledBaseConvRate();

                mGrandTotal = mGrandTotal.add(MoneyFactory.fromDouble(total));
                mGrandReconciled = mGrandReconciled.add(MoneyFactory.fromDouble(totalReconciled));
                if (total >= 0) {
                    mGrandAssets += total;
                } else {
                    mGrandDebt += total;
                }

            String accountType = accountTransaction.getAccountType().toLowerCase();
            QueryAccountBills totalForType;
            if (!mAccountTypes.contains(accountType)) {
                // add to the list of account types
                mAccountTypes.add(accountType);

                totalForType = new QueryAccountBills(getActivity());
                totalForType.setAccountType(accountType);

                // set group title
                if (AccountTypes.CASH.name().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.cash_accounts));
                } else if (AccountTypes.CHECKING.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.bank_accounts));
                } else if (AccountTypes.TERM.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.term_accounts));
                } else if (AccountTypes.CREDIT_CARD.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.credit_card_accounts));
                } else if (AccountTypes.INVESTMENT.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.investment_accounts));
                } else if (AccountTypes.LOAN.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.loan_account));
                } else if (AccountTypes.SHARES.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.shares_accounts));
                }
                mTotalsByType.put(accountType, totalForType);
            }

            totalForType = mTotalsByType.get(accountType);
            double reconciledBaseConversionRate = totalForType.getReconciledBaseConvRate() +
                    accountTransaction.getReconciledBaseConvRate();
            totalForType.setReconciledBaseConvRate(reconciledBaseConversionRate);
            double totalBaseConversionRate = totalForType.getTotalBaseConvRate() +
                    accountTransaction.getTotalBaseConvRate();
            totalForType.setTotalBaseConvRate(totalBaseConversionRate);

            List<QueryAccountBills> listOfAccountsOfType = mAccountsByType.get(accountType);
            if (listOfAccountsOfType == null) {
                listOfAccountsOfType = new ArrayList<>();
                mAccountsByType.put(accountType, listOfAccountsOfType);
            }
            if (!listOfAccountsOfType.contains(accountTransaction)) {
                listOfAccountsOfType.add(accountTransaction);
            }
        }
    }

    private ExpandableListView getExpandableListView(View view) {
        mExpandableListView = view.findViewById(R.id.listViewAccountBills);
        return mExpandableListView;
    }

    private void refreshSettings() {
        AppSettings settings = new AppSettings(getActivity());
        mHideReconciled = settings.getLookAndFeelSettings().getHideReconciledAmounts();
        
        if (!mHideBalancesSetManually) {
            mHideBalances = settings.getLookAndFeelSettings().getHideBalances();
        }

        if (txtFooterSummaryReconciled != null) {
            txtFooterSummaryReconciled.setVisibility(mHideReconciled ? View.GONE : View.VISIBLE);
        }
    }

    private void hideFab() {
        if (mFloatingActionButton != null) {
            if (HaokeMotionHelper.isReducedMotion(getActivity())) {
                mFloatingActionButton.setAlpha(0f);
                mFloatingActionButton.setClickable(false);
                return;
            }
            mFloatingActionButton.animate().cancel();
            mFloatingActionButton.animate()
                    .translationY(mFloatingActionButton.getHeight() + 120)
                    .alpha(0f)
                    .setDuration(200)
                    .start();
            mFloatingActionButton.setClickable(false);
        }
    }

    private void showFab() {
        if (mFloatingActionButton != null) {
            mFloatingActionButton.setClickable(true);
            if (HaokeMotionHelper.isReducedMotion(getActivity())) {
                mFloatingActionButton.setTranslationY(0f);
                mFloatingActionButton.setAlpha(1f);
                return;
            }
            mFloatingActionButton.animate().cancel();
            mFloatingActionButton.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(200)
                    .start();
        }
    }
}

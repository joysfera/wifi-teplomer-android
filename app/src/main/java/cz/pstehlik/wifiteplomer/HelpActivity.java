package cz.pstehlik.wifiteplomer;

import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

/**
 * Explains what the app is for and how to use its widget.
 */
public class HelpActivity extends AppCompatActivity {
    static final String WEB_URL = "https://teploty.info/";
    static final String SHOP_URL = "https://obchod.teploty.info/";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_help);
        if (getSupportActionBar() != null)
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        findViewById(R.id.web_btn).setOnClickListener(v -> openUrl(this, WEB_URL));
        findViewById(R.id.shop_btn).setOnClickListener(v -> openUrl(this, SHOP_URL));

        // Android 8+ with a supporting launcher can add the widget directly, others have to follow the text
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AppWidgetManager mgr = AppWidgetManager.getInstance(this);
            if (mgr.isRequestPinAppWidgetSupported()) {
                View addWidget = findViewById(R.id.add_widget_btn);
                addWidget.setVisibility(View.VISIBLE);
                addWidget.setOnClickListener(v ->
                    mgr.requestPinAppWidget(new ComponentName(this, WidgetProvider.class), null, null));
            }
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    static void openUrl(Context context, String url) {
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            // no web browser: show at least the address
            Toast.makeText(context, url, Toast.LENGTH_LONG).show();
        }
    }
}

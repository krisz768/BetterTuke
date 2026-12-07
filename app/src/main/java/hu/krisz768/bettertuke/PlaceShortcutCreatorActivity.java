package hu.krisz768.bettertuke;

import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.Insets;
import androidx.core.graphics.drawable.IconCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import hu.krisz768.bettertuke.UserDatabase.UserDatabase;

// Shortcut creator of the launcher's widget list, like the stop and line ones: a home screen
// shortcut that opens the route planner to a favorite place (long press on the map, star).
public class PlaceShortcutCreatorActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT < 31) {
            setTheme(R.style.DefaultPre12);
        }
        HelperProvider.RenderAllBitmap(this);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_place_shortcut);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        List<UserDatabase.FavoritePlace> Places = new UserDatabase(this).GetFavoritePlaces();
        findViewById(R.id.PlaceShortcutEmpty).setVisibility(Places.isEmpty() ? View.VISIBLE : View.GONE);

        RecyclerView Rec = findViewById(R.id.PlaceShortcutRec);
        Rec.setLayoutManager(new LinearLayoutManager(this));
        Rec.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup Parent, int ViewType) {
                return new RecyclerView.ViewHolder(LayoutInflater.from(Parent.getContext()).inflate(R.layout.search_stop_recview, Parent, false)) {
                };
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder Holder, int Position) {
                UserDatabase.FavoritePlace Place = Places.get(Position);
                ((ImageView) Holder.itemView.findViewById(R.id.SearchStopIcon)).setImageBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.LocationPin));
                ((TextView) Holder.itemView.findViewById(R.id.SearchBusStopName)).setText(Place.Label);
                Holder.itemView.setOnClickListener(v -> OnPlaceClick(Place));
            }

            @Override
            public int getItemCount() {
                return Places.size();
            }
        });
    }

    private void OnPlaceClick(UserDatabase.FavoritePlace Place) {
        if (ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            ShortcutInfoCompat Shortcut = new ShortcutInfoCompat.Builder(this, Place.ShortcutId())
                    .setIntent(Place.RouteIntent(this))
                    .setShortLabel(Place.Label)
                    .setLongLabel(getString(R.string.PlaceShortcutLongLabel, Place.Label))
                    .setIcon(IconCompat.createWithBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.LocationPin)))
                    .build();
            ShortcutManagerCompat.requestPinShortcut(this, Shortcut, null);
        }
        finish();
    }
}

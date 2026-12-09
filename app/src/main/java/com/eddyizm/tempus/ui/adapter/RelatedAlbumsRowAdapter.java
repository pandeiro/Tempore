package com.eddyizm.tempus.ui.adapter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.eddyizm.tempus.databinding.ViewAlbumRelatedRowBinding;
import com.eddyizm.tempus.interfaces.ClickCallback;
import com.eddyizm.tempus.subsonic.models.AlbumID3;

import java.util.Collections;
import java.util.List;

/**
 * One "related albums" section row for the album page (spec §9.2): a tappable header
 * above a horizontal album carousel. Renders zero items while its list is empty, so a
 * hidden row collapses instead of leaving a header behind.
 */
public class RelatedAlbumsRowAdapter extends RecyclerView.Adapter<RelatedAlbumsRowAdapter.RowHolder> {
    private final String header;
    @Nullable
    private final Runnable onHeaderClick;
    private final AlbumCarouselAdapter carouselAdapter;
    private List<AlbumID3> albums = Collections.emptyList();

    public RelatedAlbumsRowAdapter(ClickCallback click, String header, boolean showArtist, @Nullable Runnable onHeaderClick) {
        this.header = header;
        this.onHeaderClick = onHeaderClick;
        this.carouselAdapter = new AlbumCarouselAdapter(click, showArtist);
    }

    public void setItems(@Nullable List<AlbumID3> albums) {
        this.albums = albums == null ? Collections.emptyList() : albums;
        carouselAdapter.setItems(this.albums);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ViewAlbumRelatedRowBinding binding = ViewAlbumRelatedRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        return new RowHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull RowHolder holder, int position) {
        holder.binding.albumRelatedRowHeader.setText(header);
        if (onHeaderClick != null) {
            holder.binding.albumRelatedRowHeader.setOnClickListener(v -> onHeaderClick.run());
        } else {
            holder.binding.albumRelatedRowHeader.setOnClickListener(null);
            holder.binding.albumRelatedRowHeader.setClickable(false);
        }
    }

    @Override
    public int getItemCount() {
        return albums.isEmpty() ? 0 : 1;
    }

    class RowHolder extends RecyclerView.ViewHolder {
        final ViewAlbumRelatedRowBinding binding;

        RowHolder(ViewAlbumRelatedRowBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            binding.albumRelatedRowRecyclerView.setLayoutManager(
                    new LinearLayoutManager(binding.getRoot().getContext(), RecyclerView.HORIZONTAL, false));
            binding.albumRelatedRowRecyclerView.setAdapter(carouselAdapter);
            binding.albumRelatedRowRecyclerView.setHasFixedSize(true);
        }
    }
}

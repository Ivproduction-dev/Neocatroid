package org.catrobat.catroid.editor;

import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import org.catrobat.catroid.R;
import org.catrobat.catroid.raptor.GameObject;
import java.util.ArrayList;
import java.util.List;

public class HierarchyAdapter extends RecyclerView.Adapter<HierarchyAdapter.ViewHolder> {

    private static final int SELECTED_BG = 0x559999FF;


    public static class HierarchyItem {
        public final GameObject gameObject;
        public final String displayName;
        final boolean active;

        public HierarchyItem(GameObject gameObject, String displayName, boolean active) {
            this.gameObject = gameObject;
            this.displayName = displayName;
            this.active = active;
        }
    }

    private final List<HierarchyItem> items = new ArrayList<>();
    private final OnItemClickListener listener;
    private GameObject selectedObject = null;

    private List<HierarchyItem> fullList = new ArrayList<>();
    private String filterQuery = "";

    public interface OnItemClickListener {
        void onItemClick(GameObject gameObject);
    }

    public HierarchyAdapter(OnItemClickListener listener) {
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.simple_list_item_1_white_text, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        HierarchyItem currentItem = items.get(position);
        holder.textView.setText(currentItem.displayName);
        holder.bind(currentItem.gameObject, listener);

        if (currentItem.active) {
            holder.textView.setTextColor(0xFFFFFFFF);
        } else {
            holder.textView.setTextColor(0x80FFFFFF);
        }


        if (currentItem.gameObject == selectedObject) {
            holder.itemView.setBackgroundColor(SELECTED_BG);
        } else {
            holder.itemView.setBackgroundColor(Color.TRANSPARENT);
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public void updateData(List<HierarchyItem> newItems) {
        this.fullList = new ArrayList<>(newItems);
        if (!filterQuery.isEmpty()) {
            filter(filterQuery);
            return;
        }
        androidx.recyclerview.widget.DiffUtil.DiffResult diff =
                androidx.recyclerview.widget.DiffUtil.calculateDiff(new androidx.recyclerview.widget.DiffUtil.Callback() {
                    @Override
                    public int getOldListSize() {
                        return items.size();
                    }

                    @Override
                    public int getNewListSize() {
                        return newItems.size();
                    }

                    @Override
                    public boolean areItemsTheSame(int oldPos, int newPos) {
                        return items.get(oldPos).gameObject == newItems.get(newPos).gameObject;
                    }

                    @Override
                    public boolean areContentsTheSame(int oldPos, int newPos) {
                        HierarchyItem oldItem = items.get(oldPos);
                        HierarchyItem newItem = newItems.get(newPos);
                        return oldItem.displayName.equals(newItem.displayName)
                                && oldItem.active == newItem.active;
                    }
                });
        this.items.clear();
        this.items.addAll(newItems);
        diff.dispatchUpdatesTo(this);
    }

    public List<HierarchyItem> getItems() {
        return items;
    }

    public void setSelectedObject(GameObject go) {
        if (this.selectedObject == go) return;
        GameObject old = this.selectedObject;
        this.selectedObject = go;
        int oldPos = -1;
        int newPos = -1;
        for (int i = 0; i < items.size(); i++) {
            GameObject itemGo = items.get(i).gameObject;
            if (itemGo == old) oldPos = i;
            if (itemGo == go) newPos = i;
        }
        if (oldPos >= 0) notifyItemChanged(oldPos);
        if (newPos >= 0) notifyItemChanged(newPos);
        if (oldPos < 0 && newPos < 0) notifyDataSetChanged();
    }

    public void filter(String query) {
        items.clear();
        filterQuery = query.toLowerCase(java.util.Locale.ROOT).trim();
        if (filterQuery.isEmpty()) {
            items.addAll(fullList);
        } else {
            for (HierarchyItem item : fullList) {
                if (item.gameObject.name.toLowerCase(java.util.Locale.ROOT).contains(filterQuery)) {
                    items.add(item);
                }
            }
        }
        notifyDataSetChanged();
    }


    public static class ViewHolder extends RecyclerView.ViewHolder {
        public final TextView textView;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            textView = itemView.findViewById(android.R.id.text1);


            itemView.setClickable(true);
            itemView.setFocusable(true);
        }

        public void bind(final GameObject gameObject, final OnItemClickListener listener) {
            itemView.setOnClickListener(v -> listener.onItemClick(gameObject));
        }
    }
}

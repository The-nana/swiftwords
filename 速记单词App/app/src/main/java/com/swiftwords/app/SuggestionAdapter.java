package com.swiftwords.app;

import android.content.Context;
import android.widget.ArrayAdapter;
import android.widget.Filter;

import java.util.ArrayList;
import java.util.List;

/**
 * 搜索候选适配器：不预加载 8600+ 个单词，而是把输入的前缀交给 SQL 查询，
 * 每次最多返回 30 条候选。这样输入时不会在主线程上反复过滤全量列表。
 */
public class SuggestionAdapter extends ArrayAdapter<String> {

    private static final int LIMIT = 30;

    private final Filter filter = new Filter() {
        @Override
        protected FilterResults performFiltering(CharSequence constraint) {
            FilterResults results = new FilterResults();
            List<String> values = new ArrayList<>();
            if (constraint != null && constraint.length() > 0) {
                values = Db.get(getContext()).suggestWords(constraint.toString(), LIMIT);
            }
            results.values = values;
            results.count = values.size();
            return results;
        }

        @Override
        @SuppressWarnings("unchecked")
        protected void publishResults(CharSequence constraint, FilterResults results) {
            clear();
            if (results != null && results.values instanceof List) {
                for (String value : (List<String>) results.values) add(value);
            }
            notifyDataSetChanged();
        }
    };

    public SuggestionAdapter(Context context, int itemLayout) {
        super(context, itemLayout, new ArrayList<String>());
    }

    @Override
    public Filter getFilter() {
        return filter;
    }
}

package com.ratul.cameras.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * Lays camera tiles out as large as the screen allows, always 16:9, with the
 * whole block centred. A short last row is centred too.
 */
public class CameraGrid extends ViewGroup {
    private final int gap;
    private int tileW;
    private int tileH;
    private int columns = 1;

    public CameraGrid(Context c) {
        super(c);
        gap = Ui.dp(c, 24);
        setClipChildren(false);
        setClipToPadding(false);
    }

    static int columnsFor(int n) {
        if (n <= 1) return 1;
        if (n <= 4) return 2;
        if (n <= 9) return 3;
        return 4;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int h = MeasureSpec.getSize(heightSpec);
        int n = getChildCount();
        columns = columnsFor(n);
        int rows = Math.max(1, (n + columns - 1) / columns);
        int availW = w - getPaddingLeft() - getPaddingRight() - gap * (columns - 1);
        int availH = h - getPaddingTop() - getPaddingBottom() - gap * (rows - 1);
        int byWidth = availW / columns;
        int byHeight = (availH / rows) * 16 / 9;
        tileW = Math.max(0, Math.min(byWidth, byHeight));
        tileH = tileW * 9 / 16;
        for (int i = 0; i < n; i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(tileW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(tileH, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int n = getChildCount();
        if (n == 0) return;
        int rows = (n + columns - 1) / columns;
        int blockH = rows * tileH + (rows - 1) * gap;
        int top = getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom() - blockH) / 2;
        for (int row = 0; row < rows; row++) {
            int inRow = Math.min(columns, n - row * columns);
            int rowW = inRow * tileW + (inRow - 1) * gap;
            int left = getPaddingLeft() + (getWidth() - getPaddingLeft() - getPaddingRight() - rowW) / 2;
            for (int col = 0; col < inRow; col++) {
                View child = getChildAt(row * columns + col);
                int x = left + col * (tileW + gap);
                int y = top + row * (tileH + gap);
                child.layout(x, y, x + tileW, y + tileH);
            }
        }
    }
}

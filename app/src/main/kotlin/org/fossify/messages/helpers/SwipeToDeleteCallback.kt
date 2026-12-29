package org.fossify.messages.helpers

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import org.fossify.commons.extensions.applyColorFilter
import kotlin.math.abs

class SwipeToDeleteCallback(
    private val context: Context,
    private val canSwipe: (position: Int) -> Boolean,
    private val onSwiped: (viewHolder: RecyclerView.ViewHolder, direction: Int) -> Unit,
) : ItemTouchHelper.Callback() {
    private val resources = context.resources
    private val backgroundPaint = Paint().apply {
        color = ContextCompat.getColor(context, org.fossify.commons.R.color.md_red_500)
        style = Paint.Style.FILL
    }
    private val trashIcon = AppCompatResources.getDrawable(
        context,
        org.fossify.commons.R.drawable.ic_delete_vector
    )?.mutate()?.apply {
        applyColorFilter(Color.WHITE)
    }
    private val iconSize = resources.getDimensionPixelSize(org.fossify.commons.R.dimen.normal_icon_size)
    private val iconMargin = resources.getDimensionPixelSize(org.fossify.commons.R.dimen.medium_margin)

    override fun getMovementFlags(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
    ): Int {
        val position = viewHolder.bindingAdapterPosition
        if (position == RecyclerView.NO_POSITION || !canSwipe(position)) {
            return 0
        }
        return makeMovementFlags(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT)
    }

    override fun isItemViewSwipeEnabled() = true

    override fun isLongPressDragEnabled() = false

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder,
    ) = false

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
        onSwiped(viewHolder, direction)
    }

    override fun getSwipeThreshold(viewHolder: RecyclerView.ViewHolder) = SWIPE_THRESHOLD

    override fun onChildDraw(
        c: Canvas,
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        dX: Float,
        dY: Float,
        actionState: Int,
        isCurrentlyActive: Boolean,
    ) {
        if (actionState != ItemTouchHelper.ACTION_STATE_SWIPE) {
            super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            return
        }

        val itemView = viewHolder.itemView
        val maxSwipe = itemView.width * MAX_SWIPE_FRACTION
        // Limit the drag distance, but let the exit animation run to the full width.
        val drawDx = if (isCurrentlyActive) dX.coerceIn(-maxSwipe, maxSwipe) else dX
        drawSwipeBackground(c, itemView, drawDx)
        super.onChildDraw(c, recyclerView, viewHolder, drawDx, dY, actionState, isCurrentlyActive)
    }

    private fun drawSwipeBackground(canvas: Canvas, itemView: View, dX: Float) {
        if (dX == 0f) {
            return
        }

        val absDx = abs(dX).coerceAtMost(itemView.width.toFloat())
        val iconFadeDistance = (iconSize + iconMargin * 2).toFloat()
        val iconAlpha = ((absDx / iconFadeDistance) * 255).toInt().coerceIn(0, 255)
        val top = itemView.top.toFloat()
        val bottom = itemView.bottom.toFloat()
        val iconTop = itemView.top + (itemView.height - iconSize) / 2
        val icon = trashIcon

        if (dX > 0) {
            canvas.drawRect(itemView.left.toFloat(), top, itemView.left + absDx, bottom, backgroundPaint)
            icon?.apply {
                alpha = iconAlpha
                setBounds(
                    itemView.left + iconMargin,
                    iconTop,
                    itemView.left + iconMargin + iconSize,
                    iconTop + iconSize
                )
                draw(canvas)
            }
        } else {
            canvas.drawRect(itemView.right - absDx, top, itemView.right.toFloat(), bottom, backgroundPaint)
            icon?.apply {
                alpha = iconAlpha
                setBounds(
                    itemView.right - iconMargin - iconSize,
                    iconTop,
                    itemView.right - iconMargin,
                    iconTop + iconSize
                )
                draw(canvas)
            }
        }
    }

    companion object {
        private const val SWIPE_THRESHOLD = 0.25f
        private const val MAX_SWIPE_FRACTION = 0.35f
    }
}

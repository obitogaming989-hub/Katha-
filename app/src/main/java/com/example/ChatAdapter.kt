package com.example

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView

/**
 * Lightweight BaseAdapter using the ViewHolder pattern.
 * Avoids RecyclerView / AndroidX bloat so it stays fast on 3GB RAM Android 7 phones.
 */
class ChatAdapter(
    private val context: Context,
    private val items: MutableList<ChatMessage>
) : BaseAdapter() {

    private val inflater: LayoutInflater = LayoutInflater.from(context)

    private class ViewHolder(view: View) {
        val tvMessage: TextView = view.findViewById(R.id.tvMessage)
        val tvTime: TextView = view.findViewById(R.id.tvTime)
    }

    override fun getCount(): Int = items.size

    override fun getItem(position: Int): ChatMessage = items[position]

    override fun getItemId(position: Int): Long = position.toLong()

    override fun getViewTypeCount(): Int = 2

    override fun getItemViewType(position: Int): Int =
        if (items[position].isUser) TYPE_USER else TYPE_ASSISTANT

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val type = getItemViewType(position)
        val view: View
        val holder: ViewHolder

        if (convertView == null) {
            val layoutId = if (type == TYPE_USER) {
                R.layout.item_chat_user
            } else {
                R.layout.item_chat_assistant
            }
            view = inflater.inflate(layoutId, parent, false)
            holder = ViewHolder(view)
            view.tag = holder
        } else {
            view = convertView
            holder = view.tag as ViewHolder
        }

        val msg = items[position]
        holder.tvMessage.text = msg.text
        holder.tvTime.text = msg.timestamp
        return view
    }

    fun addMessage(message: ChatMessage) {
        items.add(message)
        notifyDataSetChanged()
    }

    fun replaceLastAssistant(newText: String, newTimestamp: String) {
        val lastIdx = items.indexOfLast { !it.isUser }
        if (lastIdx >= 0) {
            items[lastIdx] = ChatMessage(newText, isUser = false, timestamp = newTimestamp)
            notifyDataSetChanged()
        } else {
            addMessage(ChatMessage(newText, isUser = false, timestamp = newTimestamp))
        }
    }

    fun clearAll() {
        items.clear()
        notifyDataSetChanged()
    }

    companion object {
        private const val TYPE_USER = 0
        private const val TYPE_ASSISTANT = 1
    }
}

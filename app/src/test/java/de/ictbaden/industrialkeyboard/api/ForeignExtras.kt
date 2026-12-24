package de.ictbaden.industrialkeyboard.api

import android.content.Intent
import android.os.Parcel
import android.os.Parcelable

/** An object of a class the receiving app does not have. */
class Unknown : Parcelable {
    override fun describeContents() = 0
    override fun writeToParcel(parcel: Parcel, flags: Int) = parcel.writeInt(1)

    companion object {
        @JvmField
        val CREATOR = object : Parcelable.Creator<Unknown> {
            override fun createFromParcel(parcel: Parcel) = Unknown().also { parcel.readInt() }
            override fun newArray(size: Int) = arrayOfNulls<Unknown>(size)
        }
    }
}

/**
 * This intent as another app would send it, with an extra of an [Unknown] class: up to Android 12
 * reading any of its extras throws a BadParcelableException.
 */
fun Intent.withUnknownExtra(): Intent {
    val parcel = Parcel.obtain()
    putExtra("unknown", Unknown()).writeToParcel(parcel, 0)
    parcel.setDataPosition(0)
    return Intent.CREATOR.createFromParcel(parcel).apply { setExtrasClassLoader(object : ClassLoader(null) {}) }
}

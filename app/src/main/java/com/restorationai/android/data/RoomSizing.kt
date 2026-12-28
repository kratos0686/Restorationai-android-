package com.restorationai.android.data

import com.restorationai.core.EquipmentSizing

/** Sizes drying equipment for a saved room. The formula itself lives in :core (EquipmentSizing). */
fun EquipmentSizing.forRoom(room: RoomEntity): EquipmentSizing.Result = calculate(
    widthFt = room.widthFt.toDouble(),
    lengthFt = room.heightFt.toDouble(),
    ceilingHeightFt = room.ceilingHeightFt,
    waterClass = room.waterClass,
    waterCategory = room.waterCategory
)

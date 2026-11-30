package com.jake.duolauncher.island

import org.junit.Assert.assertEquals
import org.junit.Test

class TurnedFaceTest {
    // A turned pill 60 px across and 200 px along the edge, the camera 40 px round, 10 px in from the outer edge, a little above the middle.
    private val width = 60f
    private val height = 200f
    private val hole = PxRect(10f, 70f, 50f, 110f)

    @Test fun aCameraOnTheLeftTurnsTheFaceAQuarterBack() {
        assertEquals(-90f, TurnedFace.degrees(true), 0f)
        // Upright the face is 200 wide and 60 tall; the frame's bottom is its left, so the camera (above the middle) is right of its middle.
        assertEquals(PxRect(90f, 10f, 130f, 50f), TurnedFace.hole(hole, width, height, true))
    }

    @Test fun aCameraOnTheRightTurnsItAQuarterForward() {
        assertEquals(90f, TurnedFace.degrees(false), 0f)
        // The frame's top is the face's left; the frame's right (here the outer edge) is the face's top.
        assertEquals(PxRect(70f, 10f, 110f, 50f), TurnedFace.hole(hole, width, height, false))
    }

    @Test fun turningTheFaceBackGivesTheSameCamera() {
        // The upright hole, turned into the frame by the same quarter turn, lands where it was. (Anticlockwise: x = v, y = height - u.)
        val up = TurnedFace.hole(hole, width, height, true)
        assertEquals(hole, PxRect(up.top, height - up.right, up.bottom, height - up.left))
        val down = TurnedFace.hole(hole, width, height, false)
        assertEquals(hole, PxRect(width - down.bottom, down.left, width - down.top, down.right))
    }

    @Test fun aCentredCameraStaysCentred() {
        val centred = PxRect(10f, 80f, 50f, 120f)
        for (left in listOf(true, false)) {
            val up = TurnedFace.hole(centred, width, height, left)
            assertEquals(height / 2f, (up.left + up.right) / 2f, .01f)
            assertEquals(width / 2f, (up.top + up.bottom) / 2f, .01f)
        }
    }
}

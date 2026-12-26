package com.noop.ui.ridge

import com.noop.data.LiftMuscle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MuscleFigureSlugMappingTest {

    @Test
    fun mapsFrontAndBackAnatomicalSlugsToLiftMuscleTokens() {
        assertEquals(LiftMuscle.chest, mapBodySlugToMuscle("chest", BodySide.FRONT))
        assertEquals(LiftMuscle.chest, mapBodySlugToMuscle("upper-chest", BodySide.FRONT))
        assertEquals(LiftMuscle.chest, mapBodySlugToMuscle("lower-chest", BodySide.FRONT))
        assertEquals(LiftMuscle.frontDelts, mapBodySlugToMuscle("front-deltoid", BodySide.FRONT))
        assertEquals(LiftMuscle.sideDelts, mapBodySlugToMuscle("deltoids", BodySide.FRONT))
        assertEquals(LiftMuscle.rearDelts, mapBodySlugToMuscle("deltoids", BodySide.BACK))
        assertEquals(LiftMuscle.biceps, mapBodySlugToMuscle("biceps", BodySide.FRONT))
        assertEquals(LiftMuscle.triceps, mapBodySlugToMuscle("triceps", BodySide.BACK))
        assertEquals(LiftMuscle.forearms, mapBodySlugToMuscle("forearm", BodySide.FRONT))
        assertEquals(LiftMuscle.traps, mapBodySlugToMuscle("trapezius", BodySide.BACK))
        assertEquals(LiftMuscle.upperBack, mapBodySlugToMuscle("upper-back", BodySide.BACK))
        assertEquals(LiftMuscle.lowerBack, mapBodySlugToMuscle("lower-back", BodySide.BACK))
        assertEquals(LiftMuscle.abs, mapBodySlugToMuscle("abs", BodySide.FRONT))
        assertEquals(LiftMuscle.obliques, mapBodySlugToMuscle("obliques", BodySide.FRONT))
        assertEquals(LiftMuscle.quads, mapBodySlugToMuscle("quadriceps", BodySide.FRONT))
        assertEquals(LiftMuscle.hamstrings, mapBodySlugToMuscle("hamstring", BodySide.BACK))
        assertEquals(LiftMuscle.glutes, mapBodySlugToMuscle("gluteal", BodySide.BACK))
        assertEquals(LiftMuscle.adductors, mapBodySlugToMuscle("adductors", BodySide.FRONT))
        assertEquals(LiftMuscle.calves, mapBodySlugToMuscle("calves", BodySide.BACK))
        assertEquals(LiftMuscle.neck, mapBodySlugToMuscle("neck", BodySide.FRONT))
    }

    @Test
    fun ignoresShinsAndNonMuscleSilhouettePartsPerD221() {
        assertNull("shins / tibialis must be ignored per D2-21", mapBodySlugToMuscle("tibialis", BodySide.FRONT))
        assertNull(mapBodySlugToMuscle("head", BodySide.FRONT))
        assertNull(mapBodySlugToMuscle("hair", BodySide.BACK))
        assertNull(mapBodySlugToMuscle("hands", BodySide.FRONT))
        assertNull(mapBodySlugToMuscle("knees", BodySide.FRONT))
        assertNull(mapBodySlugToMuscle("ankles", BodySide.BACK))
        assertNull(mapBodySlugToMuscle("feet", BodySide.FRONT))
    }

    @Test
    fun resolvesBodySexFromProfileStoreString() {
        assertEquals(BodySex.FEMALE, BodySex.fromProfileSex("female"))
        assertEquals(BodySex.FEMALE, BodySex.fromProfileSex("Female"))
        assertEquals(BodySex.MALE, BodySex.fromProfileSex("male"))
        assertEquals(BodySex.MALE, BodySex.fromProfileSex(null))
        assertEquals(BodySex.MALE, BodySex.fromProfileSex("other"))
    }
}

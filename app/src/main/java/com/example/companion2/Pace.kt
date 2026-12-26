package com.example.companion2

// How fast things need to run. The phone is on all day, mostly with nobody in front of it, so the
// eyes and the camera slow down when nobody would notice: less heat and less battery wear.

// How long the eyes wait before drawing the next picture, in ms (0 = every picture the screen
// can show, 60 or 120 a second).
internal fun eyesRest(mood: Mood, eyesShut: Boolean, someoneHere: Boolean, busy: Boolean): Long = when {
    busy -> 0L
    // Closed eyes only breathe and drift: about 15 a second (not while they're still closing)
    (mood == Mood.ASLEEP || mood == Mood.DOZING) && eyesShut -> 55L
    // Awake with nobody looking: about 30 a second
    mood == Mood.IDLE && !someoneHere -> 22L
    else -> 0L
}

// The shortest time between two looks for a face, in ms (0 = every camera picture)
internal fun faceCheckGap(asleep: Boolean, resting: Boolean, seesFace: Boolean, neckOn: Boolean): Long = when {
    asleep -> 1000L
    resting -> 500L   // dozing, or the phone is warm
    !seesFace -> 200L // nobody there: five times a second is plenty to notice you arriving
    neckOn -> 0L      // the head follows you by these, so it needs every one
    else -> 66L       // the eyes glide between sightings by themselves
}

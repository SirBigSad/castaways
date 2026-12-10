package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Every anatomical part tracked per person. Each person carries a condition
 * value (0..100, 100 = healthy) for every part in {@link #ALL}.
 *
 * <p>Teeth: 32 individually tracked (upper/lower, left/right, incisor,
 * canine, premolar, molar, wisdom). Fingers: 10, toes: 10.
 */
public enum BodyPart {
    // Head and senses
    HEAD("head"), BRAIN("brain"),
    EYE_LEFT("left eye"), EYE_RIGHT("right eye"),
    EAR_LEFT("left ear"), EAR_RIGHT("right ear"),
    NOSE("nose"), MOUTH("mouth"), TONGUE("tongue"), NECK("neck"),
    // Torso and organs
    CHEST("chest"), ABDOMEN("abdomen"), HEART("heart"),
    LUNG_LEFT("left lung"), LUNG_RIGHT("right lung"),
    LIVER("liver"), STOMACH("stomach"), INTESTINES("intestines"),
    KIDNEYS("kidneys"), BLADDER("bladder"), SKIN("skin"),
    SPINE("spine"), PELVIS("pelvis"),
    // Arms
    UPPER_ARM_LEFT("left upper arm"), UPPER_ARM_RIGHT("right upper arm"),
    FOREARM_LEFT("left forearm"), FOREARM_RIGHT("right forearm"),
    HAND_LEFT("left hand"), HAND_RIGHT("right hand"),
    FINGER_L_THUMB("left thumb"), FINGER_L_INDEX("left index finger"),
    FINGER_L_MIDDLE("left middle finger"), FINGER_L_RING("left ring finger"),
    FINGER_L_PINKY("left little finger"),
    FINGER_R_THUMB("right thumb"), FINGER_R_INDEX("right index finger"),
    FINGER_R_MIDDLE("right middle finger"), FINGER_R_RING("right ring finger"),
    FINGER_R_PINKY("right little finger"),
    // Legs
    THIGH_LEFT("left thigh"), THIGH_RIGHT("right thigh"),
    SHIN_LEFT("left shin"), SHIN_RIGHT("right shin"),
    FOOT_LEFT("left foot"), FOOT_RIGHT("right foot"),
    TOE_L_BIG("left big toe"), TOE_L_2("left second toe"), TOE_L_3("left third toe"),
    TOE_L_4("left fourth toe"), TOE_L_5("left little toe"),
    TOE_R_BIG("right big toe"), TOE_R_2("right second toe"), TOE_R_3("right third toe"),
    TOE_R_4("right fourth toe"), TOE_R_5("right little toe"),
    // Teeth — 32, each tracked individually
    TOOTH_U_R_WISDOM("upper right wisdom tooth"), TOOTH_U_R_MOLAR2("upper right second molar"),
    TOOTH_U_R_MOLAR1("upper right first molar"), TOOTH_U_R_PREMOLAR2("upper right second premolar"),
    TOOTH_U_R_PREMOLAR1("upper right first premolar"), TOOTH_U_R_CANINE("upper right canine"),
    TOOTH_U_R_INCISOR2("upper right lateral incisor"), TOOTH_U_R_INCISOR1("upper right central incisor"),
    TOOTH_U_L_INCISOR1("upper left central incisor"), TOOTH_U_L_INCISOR2("upper left lateral incisor"),
    TOOTH_U_L_CANINE("upper left canine"), TOOTH_U_L_PREMOLAR1("upper left first premolar"),
    TOOTH_U_L_PREMOLAR2("upper left second premolar"), TOOTH_U_L_MOLAR1("upper left first molar"),
    TOOTH_U_L_MOLAR2("upper left second molar"), TOOTH_U_L_WISDOM("upper left wisdom tooth"),
    TOOTH_L_L_WISDOM("lower left wisdom tooth"), TOOTH_L_L_MOLAR2("lower left second molar"),
    TOOTH_L_L_MOLAR1("lower left first molar"), TOOTH_L_L_PREMOLAR2("lower left second premolar"),
    TOOTH_L_L_PREMOLAR1("lower left first premolar"), TOOTH_L_L_CANINE("lower left canine"),
    TOOTH_L_L_INCISOR2("lower left lateral incisor"), TOOTH_L_L_INCISOR1("lower left central incisor"),
    TOOTH_L_R_INCISOR1("lower right central incisor"), TOOTH_L_R_INCISOR2("lower right lateral incisor"),
    TOOTH_L_R_CANINE("lower right canine"), TOOTH_L_R_PREMOLAR1("lower right first premolar"),
    TOOTH_L_R_PREMOLAR2("lower right second premolar"), TOOTH_L_R_MOLAR1("lower right first molar"),
    TOOTH_L_R_MOLAR2("lower right second molar"), TOOTH_L_R_WISDOM("lower right wisdom tooth");

    public final String displayName;
    public final String category;

    BodyPart(String displayName) {
        this.displayName = displayName;
        if (name().startsWith("TOOTH_")) this.category = "tooth";
        else if (name().startsWith("FINGER_")) this.category = "finger";
        else if (name().startsWith("TOE_")) this.category = "toe";
        else if (name().contains("EYE") || name().contains("EAR") || name().equals("NOSE")
                || name().equals("MOUTH") || name().equals("TONGUE") || name().equals("BRAIN")
                || name().equals("HEAD") || name().equals("NECK")) this.category = "head";
        else if (name().contains("ARM") || name().contains("FOREARM") || name().contains("HAND")) this.category = "arm";
        else if (name().contains("THIGH") || name().contains("SHIN") || name().contains("FOOT")) this.category = "leg";
        else this.category = "torso";
    }

    /** All parts, in stable order (ordinal order). */
    public static final List<BodyPart> ALL =
            Collections.unmodifiableList(new ArrayList<>(java.util.Arrays.asList(values())));

    public static final int COUNT = ALL.size(); // 87 parts

    public boolean isTooth() { return category.equals("tooth"); }
}

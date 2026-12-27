package dev.kizuna.meridian.wildbeasts.server;

/** 野兽的三档，对应类人宿主的凡人、游炁、真炁。只管开几条脉和活了多久，不直接加力气。 */
public enum BeastRank {
    /** 一条脉都没开。 */
    UNOPENED,
    /** 游炁层开 1–6 条。 */
    WANDERING,
    /** 两层全开。 */
    TRUE
}

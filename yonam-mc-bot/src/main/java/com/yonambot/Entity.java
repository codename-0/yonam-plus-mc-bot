package com.yonambot;

import org.cloudburstmc.math.vector.Vector3d;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

@Getter 
@Setter
public class Entity {
    @Setter(AccessLevel.NONE)
    private int id;
    
    private Vector3d position;
    private Vector3d velocity;
    private float yRot;
    private float xRot;
    private boolean onGround;
    private double height;
    private double width;
    
    public Entity(int id) {
        this.id = id;
        this.position = Vector3d.from(0, 0, 0);
        this.velocity = Vector3d.from(0, 0, 0);
        this.yRot = 0.0f;
        this.xRot = 0.0f;
        this.onGround = true;
        this.height = 0.0;
        this.width = 0.0;
    }
}
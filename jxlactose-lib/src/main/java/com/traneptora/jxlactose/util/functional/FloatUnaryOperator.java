package com.traneptora.jxlactose.util.functional;

@FunctionalInterface
public interface FloatUnaryOperator
{
    public float applyAsFloat(float x);

    public default FloatUnaryOperator compose(FloatUnaryOperator g)
    {
        return x -> FloatUnaryOperator.this.applyAsFloat(g.applyAsFloat(x));
    }
}

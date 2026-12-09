package com.sharecampus.order.state.impl;
import com.sharecampus.order.entity.Order;
import com.sharecampus.order.state.*;
public class WaitConfirmState implements OrderState {
    public OrderStatus getStatus() { return OrderStatus.WAIT_CONFIRM; }
    public void applyRefund(Order order) { order.setStatus(OrderStatus.REFUNDING.name()); }
}

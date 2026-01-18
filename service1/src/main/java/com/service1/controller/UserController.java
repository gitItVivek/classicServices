package com.service1.controller;

import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;


@RestController
@RequestMapping("/home")
public class UserController {


    @GetMapping("/")
    public String requestMethodName() {
        return "hello vivek. " ;
    }

}

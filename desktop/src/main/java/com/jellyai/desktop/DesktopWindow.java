package com.jellyai.desktop;

import javax.swing.*;
import java.awt.*;
import java.nio.file.*;

class DesktopWindow {
    static void open(String title,String mascot) {
        SwingUtilities.invokeLater(()->{
            JFrame frame=new JFrame(title);frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);frame.setSize(900,650);frame.setLocationRelativeTo(null);
            JTextArea history=new JTextArea();history.setEditable(false);history.setLineWrap(true);history.setWrapStyleWord(true);history.setBackground(Color.BLACK);history.setForeground(Color.WHITE);history.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,16));
            JTextField input=new JTextField();JButton send=new JButton("Отправить");JLabel brand=new JLabel(mascot+"  "+title);brand.setForeground(Color.WHITE);brand.setFont(new Font(Font.SANS_SERIF,Font.BOLD,22));
            JPanel top=new JPanel(new FlowLayout(FlowLayout.LEFT));top.setBackground(Color.BLACK);top.add(brand);
            JPanel bottom=new JPanel(new BorderLayout(8,8));bottom.add(input,BorderLayout.CENTER);bottom.add(send,BorderLayout.EAST);
            frame.add(top,BorderLayout.NORTH);frame.add(new JScrollPane(history),BorderLayout.CENTER);frame.add(bottom,BorderLayout.SOUTH);
            Path root;try{root=Paths.get(DesktopWindow.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();}catch(Exception ex){root=Paths.get(System.getProperty("user.dir"));}
            DesktopModel model=new DesktopModel(root);
            Runnable submit=()->{String q=input.getText().trim();if(q.isEmpty())return;input.setText("");history.append("\nТы: "+q+"\n"+title+": генерирую локально…\n");
                send.setEnabled(false);new SwingWorker<String,Void>(){protected String doInBackground()throws Exception{return model.generate(q);}protected void done(){send.setEnabled(true);try{history.append(title+": "+get()+"\n");}catch(Exception e){history.append("Ошибка: "+e.getMessage()+"\n");}}}.execute();};
            send.addActionListener(e->submit.run());input.addActionListener(e->submit.run());
            frame.setVisible(true);history.append("Модель работает локально после установки папки models.\n");
        });
    }
}
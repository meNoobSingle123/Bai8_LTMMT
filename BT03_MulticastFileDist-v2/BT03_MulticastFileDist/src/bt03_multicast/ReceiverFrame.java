package bt03_multicast;

import java.awt.*;
import java.io.File;
import javax.swing.*;
import javax.swing.border.TitledBorder;

public class ReceiverFrame extends JFrame {

    public JTextField txtGroupIp, txtMulticastPort, txtSenderNackPort, txtSaveDir;
    public JComboBox<String> cboInterface;
    public JButton btnRefreshNic, btnChooseDir;
    public JCheckBox chkAutoNack;
    public JTextField txtNackDelayMaxMs;

    public JButton btnJoin, btnLeave, btnSendNackNow, btnClearLog;

    public JLabel lblFileName, lblFileSize, lblTotalBlocks, lblExpectedSha, lblActualSha, lblShaStatus;

    public JProgressBar progressBar;
    public JLabel lblReceivedBlocks, lblMissingCount;
    public JTextArea txtMissingRanges;

    public JTextArea txtLog;

    public ReceiverFrame() {
        setTitle("BT03 - RECEIVER Nhóm 07 (M071 - Nhận tệp Multicast)");
        setSize(920, 700);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        initUI();
    }

    private void initUI() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JPanel pnlConn = new JPanel(new GridBagLayout());
        pnlConn.setBorder(new TitledBorder("1. Cấu hình tham gia nhóm Multicast Nhóm 07 (ID: M071) & Lưu tệp"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.fill = GridBagConstraints.HORIZONTAL;

        txtGroupIp = new JTextField(PacketCodec.DEFAULT_GROUP_IP);
        txtMulticastPort = new JTextField(String.valueOf(PacketCodec.DEFAULT_MC_PORT));
        txtSenderNackPort = new JTextField(String.valueOf(PacketCodec.DEFAULT_NACK_PORT));
        cboInterface = new JComboBox<>();
        btnRefreshNic = new JButton("Quét NIC");
        txtSaveDir = new JTextField(new File("received").getAbsolutePath());
        txtSaveDir.setEditable(false);
        btnChooseDir = new JButton("Chọn thư mục...");
        chkAutoNack = new JCheckBox("Tự động gửi NACK (unicast, chờ ngẫu nhiên)", true);
        txtNackDelayMaxMs = new JTextField("300");

        c.gridx = 0; c.gridy = 0; c.weightx = 0; pnlConn.add(new JLabel("Group IP:"), c);
        c.gridx = 1; c.weightx = 1; pnlConn.add(txtGroupIp, c);
        c.gridx = 2; c.weightx = 0; pnlConn.add(new JLabel("Port MC:"), c);
        c.gridx = 3; c.weightx = 0.7; pnlConn.add(txtMulticastPort, c);

        c.gridx = 0; c.gridy = 1; c.weightx = 0; pnlConn.add(new JLabel("Card mạng:"), c);
        c.gridx = 1; c.weightx = 1; pnlConn.add(cboInterface, c);
        c.gridx = 2; c.weightx = 0; pnlConn.add(btnRefreshNic, c);
        JPanel pnlNackPort = new JPanel(new BorderLayout(4, 0));
        pnlNackPort.add(new JLabel("Port NACK:"), BorderLayout.WEST);
        pnlNackPort.add(txtSenderNackPort, BorderLayout.CENTER);
        c.gridx = 3; c.weightx = 0.7; pnlConn.add(pnlNackPort, c);

        c.gridx = 0; c.gridy = 2; c.weightx = 0; pnlConn.add(new JLabel("Lưu tệp tại:"), c);
        c.gridx = 1; c.gridwidth = 2; c.weightx = 1; pnlConn.add(txtSaveDir, c);
        c.gridx = 3; c.gridwidth = 1; c.weightx = 0; pnlConn.add(btnChooseDir, c);

        c.gridx = 0; c.gridy = 3; c.gridwidth = 2; pnlConn.add(chkAutoNack, c);
        c.gridx = 2; c.gridwidth = 1; pnlConn.add(new JLabel("Chờ tối đa (ms):"), c);
        c.gridx = 3; c.gridwidth = 1; pnlConn.add(txtNackDelayMaxMs, c);

        JPanel pnlBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        btnJoin = new JButton("Tham gia nhóm & Nhận");
        btnLeave = new JButton("Rời nhóm / Dừng");
        btnLeave.setEnabled(false);
        btnSendNackNow = new JButton("Gửi NACK ngay");
        btnClearLog = new JButton("Xóa log");
        pnlBtns.add(btnJoin);
        pnlBtns.add(btnLeave);
        pnlBtns.add(btnSendNackNow);
        pnlBtns.add(btnClearLog);

        JPanel topWrap = new JPanel(new BorderLayout(4, 4));
        topWrap.add(pnlConn, BorderLayout.CENTER);
        topWrap.add(pnlBtns, BorderLayout.SOUTH);

        JPanel midWrap = new JPanel(new GridLayout(1, 2, 10, 0));

        JPanel pnlFileInfo = new JPanel(new GridLayout(6, 2, 4, 4));
        pnlFileInfo.setBorder(new TitledBorder("2. Thông tin tệp & Kiểm tra SHA-256"));
        lblFileName = new JLabel("-");
        lblFileSize = new JLabel("-");
        lblTotalBlocks = new JLabel("-");
        lblExpectedSha = new JLabel("-");
        lblActualSha = new JLabel("-");
        lblShaStatus = new JLabel("-");
        pnlFileInfo.add(new JLabel("Tên tệp:")); pnlFileInfo.add(lblFileName);
        pnlFileInfo.add(new JLabel("Kích thước:")); pnlFileInfo.add(lblFileSize);
        pnlFileInfo.add(new JLabel("Tổng số khối:")); pnlFileInfo.add(lblTotalBlocks);
        pnlFileInfo.add(new JLabel("SHA-256 gốc:")); pnlFileInfo.add(lblExpectedSha);
        pnlFileInfo.add(new JLabel("SHA-256 nhận:")); pnlFileInfo.add(lblActualSha);
        pnlFileInfo.add(new JLabel("Trạng thái:")); pnlFileInfo.add(lblShaStatus);

        JPanel pnlProgress = new JPanel(new BorderLayout(6, 6));
        pnlProgress.setBorder(new TitledBorder("3. Tiến độ & Dải khối còn thiếu"));
        progressBar = new JProgressBar(0, 100);
        progressBar.setStringPainted(true);
        progressBar.setValue(0);

        JPanel pnlCounts = new JPanel(new GridLayout(1, 2, 6, 0));
        lblReceivedBlocks = new JLabel("-");
        lblMissingCount = new JLabel("-");
        JPanel pRec = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        pRec.add(new JLabel("Đã nhận:")); pRec.add(lblReceivedBlocks);
        JPanel pMis = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        pMis.add(new JLabel("Còn thiếu:")); pMis.add(lblMissingCount);
        pnlCounts.add(pRec);
        pnlCounts.add(pMis);

        txtMissingRanges = new JTextArea(4, 20);
        txtMissingRanges.setEditable(false);
        txtMissingRanges.setLineWrap(true);
        txtMissingRanges.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));

        JPanel progTop = new JPanel(new BorderLayout(4, 4));
        progTop.add(progressBar, BorderLayout.NORTH);
        progTop.add(pnlCounts, BorderLayout.SOUTH);

        pnlProgress.add(progTop, BorderLayout.NORTH);
        pnlProgress.add(new JScrollPane(txtMissingRanges), BorderLayout.CENTER);

        midWrap.add(pnlFileInfo);
        midWrap.add(pnlProgress);

        JPanel pnlLog = new JPanel(new BorderLayout());
        pnlLog.setBorder(new TitledBorder("Nhật ký nhận gói / NACK / Lọc M071"));
        txtLog = new JTextArea(10, 40);
        txtLog.setEditable(false);
        txtLog.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        pnlLog.add(new JScrollPane(txtLog), BorderLayout.CENTER);

        JPanel centerPanel = new JPanel(new BorderLayout(8, 8));
        centerPanel.add(midWrap, BorderLayout.NORTH);
        centerPanel.add(pnlLog, BorderLayout.CENTER);

        root.add(topWrap, BorderLayout.NORTH);
        root.add(centerPanel, BorderLayout.CENTER);
        setContentPane(root);
    }

    public static void main(String[] args) {
        System.setProperty("java.net.preferIPv4Stack", "true");
        SwingUtilities.invokeLater(() -> {
            ReceiverFrame frame = new ReceiverFrame();
            new ReceiverController(frame);
            frame.setVisible(true);
        });
    }
}

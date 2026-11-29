package com.wdiodemoapp.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.wdiodemoapp.databinding.FragmentHomeBinding
import com.wdiodemoapp.uiidentifiers.HomeIds
import com.wdiodemoapp.uiidentifiers.ScreenIds

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.homeScreen.contentDescription = ScreenIds.HOME
        binding.brandBadge.contentDescription = HomeIds.BRAND_BADGE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
